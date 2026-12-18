#!/usr/bin/env bash
set -euo pipefail
umask 077

failure='RabbitMQ provisioning failed; inspect broker configuration without printing secrets'
trap 'printf "%s\n" "$failure" >&2' ERR
auth=$(mktemp)
trap 'rm -f -- "$auth"' EXIT
printf 'Authorization: Basic %s\n' "$(printf '%s:%s' "$RABBITMQ_ADMIN_USER" "$RABBITMQ_ADMIN_PASSWORD" | base64 | tr -d '\n')" > "$auth"

call() {
    local method=$1 path=$2
    shift 2
    curl --disable --silent --fail --noproxy '*' --path-as-is --max-time 5 --request "$method" \
        --header "@$auth" --header 'Content-Type: application/json' "$@" "http://rabbitmq:15672/api/$path"
}

uri() { printf '%s' "$1" | jq -sRr @uri; }

ready=false
for (( attempt = 0; attempt < 30; attempt++ )); do
    if call GET overview >/dev/null; then
        ready=true
        break
    fi
    sleep 2
done
if [[ $ready != true ]]; then echo 'Broker management API unavailable' >&2; exit 1; fi

vhost=$(uri "$RABBITMQ_VHOST")
call PUT "vhosts/$vhost" --data-binary '{}' >/dev/null

provision_user() {
    local user password_key configure write read path grants grant
    user=$(uri "$1")
    password_key=$2
    configure=$3
    write=$4
    read=$5
    path="users/$user"
    jq -nc --arg variable "$password_key" '{password:env[$variable], tags:""}' |
        call PUT "$path" --data-binary @- >/dev/null
    grants=$(call GET "$path/permissions" | jq -r --arg vhost "$RABBITMQ_VHOST" '
        if type == "array" then .[] | .vhost | select(. != $vhost) | @uri else error("Expected grants array") end')
    if [[ -n $grants ]]; then
        while IFS= read -r grant; do
            call DELETE "permissions/$grant/$user" >/dev/null
        done <<< "$grants"
    fi
    jq -nc --arg configure "$configure" --arg write "$write" --arg read "$read" \
        '{configure:$configure, write:$write, read:$read}' |
        call PUT "permissions/$vhost/$user" --data-binary @- >/dev/null
}

provision_user "$RABBITMQ_APP_USER" RABBITMQ_APP_PASSWORD '.*' '.*' '.*'
echo 'RabbitMQ scoped application access provisioned'

failure='RabbitMQ topology/ACL provisioning failed; existing queues were preserved'
for exchange in submission.events evaluation.events meetcode.dlx evaluation.quarantine battle.events; do
    call PUT "exchanges/$vhost/$exchange" --data-binary \
        '{"type":"topic","durable":true,"auto_delete":false,"internal":false,"arguments":{}}' >/dev/null
done

declare_queue() {
    jq -nc --argjson arguments "$2" '{durable:true, auto_delete:false, arguments:$arguments}' |
        call PUT "queues/$vhost/$1" --data-binary @- >/dev/null
}

for queue in evaluation.requested.v1 recommendation.graded.v1 battle.graded.v1 submission.evaluation.dlq.v1; do
    declare_queue "$queue" '{}'
done
declare_queue evaluation.requested.quarantine.v1 '{"x-queue-type":"quorum"}'
declare_queue battle.graded.dlq.v1 '{"x-queue-type":"quorum"}'
declare_queue recommendation.graded.dlq.v1 '{"x-queue-type":"quorum"}'
declare_queue battle.submission-status.v1 '{}'
declare_queue battle.submission-status.dlq.v1 '{"x-queue-type":"quorum","x-message-ttl":604800000}'
declare_queue battle.finalized.audit.v1 '{"x-message-ttl":604800000}'
declare_queue user.rating.v1 '{"x-queue-type":"quorum"}'
declare_queue user.rating.dlq.v1 '{"x-queue-type":"quorum"}'
declare_queue submission.evaluation.v1 '{"x-dead-letter-exchange":"meetcode.dlx","x-dead-letter-routing-key":"submission.evaluation.failed.v1"}'

bind() {
    jq -nc --arg key "$3" '{routing_key:$key, arguments:{}}' |
        call POST "bindings/$vhost/e/$1/q/$2" --data-binary @- >/dev/null
}
bind submission.events evaluation.requested.v1 submission.requested.v1
bind evaluation.events submission.evaluation.v1 evaluation.started.v1
bind evaluation.events submission.evaluation.v1 evaluation.completed.v1
bind submission.events recommendation.graded.v1 submission.graded.v1
bind submission.events battle.graded.v1 submission.graded.v1
for transition in pending queued running completed; do
    bind submission.events battle.submission-status.v1 "battle.submission.$transition.v1"
done
bind meetcode.dlx submission.evaluation.dlq.v1 submission.evaluation.failed.v1
bind evaluation.quarantine evaluation.requested.quarantine.v1 evaluation.requested.failed.v1
bind meetcode.dlx battle.graded.dlq.v1 battle.graded.failed.v1
bind meetcode.dlx recommendation.graded.dlq.v1 recommendation.graded.failed.v1
bind meetcode.dlx battle.submission-status.dlq.v1 battle.submission-status.failed.v1
bind battle.events battle.finalized.audit.v1 battle.finalized.v1
bind battle.events user.rating.v1 battle.finalized.v1
bind meetcode.dlx user.rating.dlq.v1 user.rating.failed.v1
call PUT "policies/$vhost/user-rating-dead-letter" --data-binary \
    '{"pattern":"^user[.]rating[.]v1$","apply-to":"queues","definition":{"dead-letter-exchange":"meetcode.dlx","dead-letter-routing-key":"user.rating.failed.v1"},"priority":0}' >/dev/null
call PUT "policies/$vhost/battle-graded-dead-letter" --data-binary \
    '{"pattern":"^battle[.]graded[.]v1$","apply-to":"queues","definition":{"dead-letter-exchange":"meetcode.dlx","dead-letter-routing-key":"battle.graded.failed.v1"},"priority":0}' >/dev/null
call PUT "policies/$vhost/recommendation-graded-dead-letter" --data-binary \
    '{"pattern":"^recommendation[.]graded[.]v1$","apply-to":"queues","definition":{"dead-letter-exchange":"meetcode.dlx","dead-letter-routing-key":"recommendation.graded.failed.v1"},"priority":0}' >/dev/null
call PUT "policies/$vhost/battle-submission-status-dead-letter" --data-binary \
    '{"pattern":"^battle[.]submission-status[.]v1$","apply-to":"queues","definition":{"dead-letter-exchange":"meetcode.dlx","dead-letter-routing-key":"battle.submission-status.failed.v1"},"priority":0}' >/dev/null

scoped_user() {
    local name_key="RABBITMQ_${1}_USER" password_key="RABBITMQ_${1}_PASSWORD"
    provision_user "${!name_key}" "$password_key" "$3" "$2" "$3"
}
scoped_user SUBMISSION '^submission[.]events$' '^submission[.]evaluation[.]v1$'
scoped_user EVALUATION '^evaluation[.](events|quarantine)$' '^evaluation[.]requested[.]v1$'
scoped_user BATTLE '^battle[.]events$' '^battle[.](graded|submission-status)[.]v1$'
if [[ -n ${RABBITMQ_USER_USER:-} && -n ${RABBITMQ_USER_PASSWORD:-} ]]; then
    scoped_user USER '^$' '^user[.]rating[.]v1$'
fi
scoped_user RECOMMENDATION '^$' '^recommendation[.]graded[.]v1$'
echo 'RabbitMQ durable topology and scoped runtime broker users provisioned'
