# Phase 05 runners

The three Dockerfiles share a trusted wrapper and accept reviewed, digest-pinned base images through `BASE_IMAGE`. Build them only on the dedicated judge using `scripts/build-phase05-runners.sh`. See the [local runbook](../../docs/phase-05/RUNBOOK.md) and [sandbox policy](../../docs/phase-05/SANDBOX_SECURITY.md).
