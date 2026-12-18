# Selected versions
| Component | Version | Source |
| --- | --- | --- |
| Java | 21 LTS | https://docs.oracle.com/en/java/javase/21/ |
| Spring Boot | 3.5.16 | https://docs.spring.io/spring-boot/3.5/system-requirements.html |
| Spring Cloud | 2025.0.3 | https://spring.io/projects/spring-cloud/ |
| springdoc | 2.8.17 | https://springdoc.org/ |
| Maven / Wrapper | 3.9.11 / 3.3.4 | https://maven.apache.org/wrapper/ |
| Compiler / Enforcer | 3.14.1 / 3.6.2 | https://maven.apache.org/plugins/ |
| Surefire / Failsafe | 3.5.4 | https://maven.apache.org/surefire/ |
| MinIO Java | 8.5.17 | https://github.com/minio/minio-java |
| PostgreSQL | 17.7-alpine | https://hub.docker.com/_/postgres |
| MongoDB | 8.0.17 | https://hub.docker.com/_/mongo |
| Redis | 7.4.7-alpine | https://hub.docker.com/_/redis |
| RabbitMQ | 4.1.6-management-alpine | https://hub.docker.com/_/rabbitmq |
| MinIO server / client | RELEASE.2025-04-22T22-12-26Z / RELEASE.2025-04-16T18-13-26Z | https://github.com/minio/minio/releases |
| Python bootstrap | 3.13.9-alpine | https://hub.docker.com/_/python |

Boot 3.5 / Cloud 2025.0 / springdoc 2.8 is a compatible family. This implementation chooses the established Spring MVC/Jackson 2 family rather than introducing Boot 4 API migration. The Cloud support matrix now lists 2025.0 outside current OSS support; assess an upgrade to Boot 4 / Cloud 2025.1 before protected or production deployment. This is a local foundation, not a production maintenance claim. Boot/Cloud/springdoc artifact versions were checked against Maven Central metadata; no dependency resolution/build or image pull was executed. Image tags are exact but not digest-pinned and availability/Apple Silicon manifests remain unverified. Other library versions are inherited from Boot or Cloud BOM; compatibility verification remains enabled. Local project version alone uses SNAPSHOT.

Phase04 adds Boot-managed Spring Retry and Boot-managed Testcontainers PostgreSQL/Rabbit modules for source tests; no framework family was upgraded. Dependency resolution for these additions was not run.
