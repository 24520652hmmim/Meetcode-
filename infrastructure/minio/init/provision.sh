#!/bin/sh
set -eu
case "$PROBLEM_S3_BUCKET" in ''|*[!a-z0-9.-]*) echo 'Invalid bucket name' >&2; exit 1;; esac
umask 077
export MC_CONFIG_DIR=/tmp/meetcode-mc
trap 'rm -rf "$MC_CONFIG_DIR" /tmp/meetcode-policy.json' EXIT
mc alias set local http://minio:9000 "$MINIO_ROOT_USER" "$MINIO_ROOT_PASSWORD" >/dev/null
mc mb --ignore-existing "local/$PROBLEM_S3_BUCKET" >/dev/null
mc anonymous set none "local/$PROBLEM_S3_BUCKET" >/dev/null
cat > /tmp/meetcode-policy.json <<JSON
{"Version":"2012-10-17","Statement":[{"Effect":"Allow","Action":["s3:GetBucketLocation","s3:ListBucket"],"Resource":["arn:aws:s3:::$PROBLEM_S3_BUCKET"]},{"Effect":"Allow","Action":["s3:GetObject","s3:PutObject","s3:DeleteObject"],"Resource":["arn:aws:s3:::$PROBLEM_S3_BUCKET/testcases/*"]}]}
JSON
mc admin policy create local meetcode-problem /tmp/meetcode-policy.json >/dev/null
# Explicit local credential reconciliation; retained objects are not altered.
mc admin user add local "$PROBLEM_S3_ACCESS_KEY" "$PROBLEM_S3_SECRET_KEY" >/dev/null
mc admin policy attach local meetcode-problem --user "$PROBLEM_S3_ACCESS_KEY" >/dev/null
