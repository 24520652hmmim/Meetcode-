# Compile the original pinned MinIO releases from upstream source.
FROM golang:1.24.13-alpine AS compiler
ENV CGO_ENABLED=0 GOTOOLCHAIN=local

FROM compiler AS server
RUN go install github.com/minio/minio@v0.0.0-20250422221226-0d7408fc9969

FROM compiler AS client
RUN go install github.com/minio/mc@v0.0.0-20250416181326-b00526b153a3

FROM alpine:3.23.8
RUN apk add --no-cache ca-certificates curl
COPY --from=server /go/bin/minio /usr/local/bin/minio
COPY --from=client /go/bin/mc /usr/local/bin/mc
ENTRYPOINT ["/usr/local/bin/minio"]
