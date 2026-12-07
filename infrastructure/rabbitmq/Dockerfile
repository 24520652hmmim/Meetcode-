FROM alpine:3.23.8
RUN apk add --no-cache bash curl jq
COPY provision.sh /bootstrap/provision.sh
ENTRYPOINT ["/bin/bash", "/bootstrap/provision.sh"]
