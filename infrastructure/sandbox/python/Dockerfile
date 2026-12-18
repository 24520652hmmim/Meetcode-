ARG BASE_IMAGE
FROM ${BASE_IMAGE}
COPY --chmod=0555 runner /usr/local/bin/meetcode-runner
ENV MEETCODE_RUNNER=python
WORKDIR /work
USER 65532:65532
ENTRYPOINT ["/usr/local/bin/meetcode-runner"]
