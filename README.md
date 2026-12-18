# MeetCode

MeetCode là nền tảng luyện thuật toán. Người dùng có thể đăng ký, duyệt đề, viết và nộp lời giải Python, C++ hoặc Java, rồi xem lịch sử nộp bài. Admin quản lý đề, phiên bản đề và test case. Backend còn cung cấp phòng đấu, ghép trận theo Elo, bảng xếp hạng và gợi ý bài luyện theo kỹ năng. Gemini có thể xếp lại danh sách gợi ý khi được bật. Chế độ dựa trên quy tắc dùng được khi chưa cấu hình Gemini.

Frontend dùng React, TypeScript, Vite và Monaco Editor. Backend dùng Java 21, Spring Boot, Spring Cloud Gateway và Maven Wrapper. Frontend gửi yêu cầu qua Gateway. Submission Service phát job qua RabbitMQ. Khi một judge được bật, Evaluation Service lấy phiên bản đề đã được ghim cho lượt nộp, chạy code với test case trong sandbox và gửi kết quả lại qua RabbitMQ.

## Chạy local

Sau khi đã cài đặt lần đầu, mở Docker Desktop, chạy `./scripts/dev-up.sh`, khởi động các backend cần dùng rồi chạy `npm run dev` trong `frontend/`. Truy cập **[http://localhost:5173](http://localhost:5173)**.

Chuẩn bị **Java 21**, **Node.js 22.12+** và npm, **Docker Compose v2**, Bash, OpenSSL, jq và curl. Trên macOS, mở Docker Desktop và đợi `docker info` trả về thông tin server. Trên Windows, chạy các lệnh Bash trong WSL có bật Docker integration. Chạy các lệnh dưới đây từ thư mục gốc của repo, trừ chỗ có `cd`.

<a name="1-initialize-configuration-and-start-infrastructure"></a>

### 1. Tạo cấu hình và bật hạ tầng

```bash
./scripts/init-local-env.sh
./scripts/init-auth-env.sh
./scripts/init-problem-machine-env.sh
./scripts/init-submission-env.sh
./scripts/dev-up.sh
./scripts/compose.sh ps
```

Các script tạo file `.env` riêng cho từng service, khóa JWT và thông tin xác thực nội bộ. Chúng giữ cấu hình local đã có. `dev-up.sh` khởi động năm dịch vụ hạ tầng bằng Docker Compose và thiết lập database, queue RabbitMQ cùng bucket MinIO. Lần đầu cần tải image và build MinIO nên có thể mất vài phút.

File cấu hình hạ tầng là `infrastructure/.env`. Mỗi backend đọc `backend/<service>/.env`. Nếu PostgreSQL hoặc MongoDB bị trùng cổng, đổi cổng host trong `infrastructure/.env` và cập nhật cùng cổng ở các service kết nối. Giữ khóa và mật khẩu trong file local. [Chi tiết cấu hình môi trường](docs/ENVIRONMENT_LAYOUT.md)

### 2. Build và chạy backend

Trên macOS, chọn Java 21 trong terminal build và từng terminal chạy service nếu máy đang mặc định dùng Java khác.

```bash
export JAVA_HOME=$(/usr/libexec/java_home -v 21)
export PATH="$JAVA_HOME/bin:$PATH"
```

```bash
(cd backend && ./mvnw -B -ntp -DskipTests package)
```

Sửa các biến **đã có** trong `backend/api-gateway/.env` để bật API đăng nhập, đề bài và nộp bài.

```dotenv
AUTH_USER_ROUTES_ENABLED=true
PROBLEM_ROUTES_ENABLED=true
SUBMISSION_ROUTES_ENABLED=true
```

Chạy mỗi lệnh trong một terminal riêng, từ thư mục gốc.

```bash
./scripts/run-service.sh user-service
./scripts/run-service.sh problem-service
./scripts/run-service.sh submission-service
./scripts/run-service.sh api-gateway
```

Để khởi động đủ bảy tiến trình backend, mở thêm ba terminal.

```bash
./scripts/run-service.sh evaluation-service
./scripts/run-service.sh battle-service
./scripts/run-service.sh recommendation-service
```

Để bật API của các tính năng bổ sung, cấu hình các feature flag tương ứng rồi khởi động lại service đã đổi cấu hình.

| Tính năng | Thiết lập local |
| --- | --- |
| Phòng đấu và ghép trận | Chạy `./scripts/init-battle-env.sh`. Bật `BATTLE_ENABLED` ở Battle Service và `BATTLE_ROUTES_ENABLED` ở Gateway. [Hướng dẫn Battle](docs/phase-07/BATTLE_AND_MATCHMAKING.md) |
| WebSocket trận đấu | Bật `BATTLE_REALTIME_ENABLED` ở Battle và Submission Service, cùng `BATTLE_REALTIME_ROUTES_ENABLED` ở Gateway. [Hướng dẫn WebSocket](docs/phase-08/BATTLE_REALTIME.md) |
| Elo và bảng xếp hạng | Bật `USER_RATING_ENABLED` và `USER_LEADERBOARD_ENABLED` ở User Service. [Lịch sử rating](docs/phase-09/BE-122-rating-history.md) |
| Hồ sơ kỹ năng và gợi ý | Bật `RECOMMENDATION_ENABLED` ở Recommendation Service và `RECOMMENDATION_ROUTES_ENABLED` ở Gateway. [Hướng dẫn gợi ý và Gemini](docs/phase-13/RECOMMENDATIONS.md) |
| Chấm code | Evaluation mặc định chỉ mở endpoint quản lý. Để nhận verdict thật, cấu hình judge Linux riêng và các runner image theo [runbook Evaluation](docs/phase-05/RUNBOOK.md). |
| Chạy thử code | Bật judge, sau đó cấu hình Gateway và Evaluation Service theo [hướng dẫn Run code](docs/CODE_RUN.md). |

### 3. Chạy frontend

```bash
cd frontend
[ -f .env ] || cp .env.example .env
```

Trong `frontend/.env`, sửa các biến sau để dùng API local.

```dotenv
VITE_API_BASE_URL=/api/v1
VITE_DEMO_FEATURES=false
VITE_SUBMISSION_MODE=queued-only
GATEWAY_TARGET=http://127.0.0.1:8080
```

```bash
npm ci
npm run dev
```

Mở **[http://localhost:5173](http://localhost:5173)**. Dùng đúng hostname `localhost` để khớp origin đăng nhập mặc định. Vite chuyển tiếp `/api` đến Gateway.

- `queued-only` cho phép nộp code và theo dõi hàng đợi. Bài chờ verdict cho đến khi có worker chấm. Sau khi judge đã sẵn sàng, đổi thành `VITE_SUBMISSION_MODE=evaluation` rồi khởi động lại Vite.
- Các trang Battle, Leaderboard và AI Practice gọi API thật qua Gateway. Bật backend và feature flag tương ứng ở bước 2. Gợi ý vẫn hoạt động ở chế độ dựa trên quy tắc khi chưa bật Gemini.

### 4. Thêm đề để luyện tập

Danh mục trên môi trường mới có thể trống. Admin có thể tạo và publish đề tại `/admin/problems`. Repo cũng có **7.500 cặp input/output cho 75 bài Blind 75** tại [seeds/blind75/cases](seeds/blind75/cases). Để đưa dữ liệu vào hệ thống, làm theo [hướng dẫn import Blind 75](seeds/blind75/README.md). Importer cần tài khoản có quyền `ADMIN`. Editor của các bài Blind 75 mở trống. Người dùng tự viết chương trình đọc stdin và in đáp án ra stdout. Nếu đã seed phiên bản có code mẫu, dùng `--templates-only` để bỏ code mẫu và giữ bộ testcase hiện có. Xem [quy trình cấp quyền local](docs/phase-04/OPERATIONS.md) nếu chưa có tài khoản admin.

## Địa chỉ local

| Backend | Cổng | Phụ trách |
| --- | --- | --- |
| API Gateway | 8080 | Định tuyến public API, JWT, CORS và giới hạn request |
| User Service | 8081 | Đăng nhập, hồ sơ, Elo và bảng xếp hạng |
| Problem Service | 8082 | Danh mục, phiên bản đề và metadata test case |
| Submission Service | 8083 | Lưu lượt nộp, chuyển job sang RabbitMQ và trả trạng thái |
| Evaluation Service | 8084 | Chấm bài trên judge riêng và phát kết quả |
| Battle Service | 8085 | Phòng đấu, ghép trận, deadline và kết quả trận |
| Recommendation Service | 8086 | Hồ sơ kỹ năng và gợi ý bài luyện |

| Hạ tầng Docker | Cổng host mặc định | Vai trò |
| --- | --- | --- |
| PostgreSQL | `5432` | Database riêng cho User, Submission, Battle và Recommendation |
| MongoDB | `27017` | Đề bài, phiên bản và tham chiếu tới dữ liệu test case |
| Redis | `6379` | Cache, rate limit, hàng đợi ghép trận và bảng xếp hạng |
| RabbitMQ | `5672` cho ứng dụng, [`15672`](http://localhost:15672) cho quản trị | Truyền job chấm và sự kiện giữa các service |
| MinIO | `9000` cho S3 API, [`9001`](http://localhost:9001) cho console | Lưu file input và expected output của test case |

Các cổng hạ tầng thực tế lấy từ `infrastructure/.env`. Đăng nhập RabbitMQ UI và MinIO Console bằng tài khoản quản trị local tương ứng trong file đó.

## Kiểm tra và dừng

```bash
./scripts/compose.sh ps -a
./scripts/compose.sh logs --tail=80 rabbitmq
curl -fsS http://localhost:8080/actuator/health/readiness
curl -fsS http://localhost:5173/api/v1/problems
```

- Nếu Docker báo không kết nối được daemon, mở Docker Desktop và kiểm tra lại bằng `docker info`.
- Nếu trang web báo `502`, kiểm tra Gateway ở cổng 8080, service nhận request và `GATEWAY_TARGET`.
- Nếu đăng nhập hoặc đăng ký trả `403`, mở web qua `http://localhost:5173` và kiểm tra `AUTH_ALLOWED_ORIGINS` ở Gateway và User Service.
- Nếu nộp bài bị treo ở trạng thái chờ, kiểm tra worker Evaluation và cấu hình judge trong [runbook](docs/phase-05/RUNBOOK.md).

Với cách chạy Maven và Vite ở trên, dừng từng terminal bằng `Ctrl+C`, sau đó chạy `./scripts/dev-down.sh` để dừng hạ tầng và giữ dữ liệu trong Docker volumes.

### Phiên Docker chạy cả frontend và backend

Nếu máy đã được thiết lập file local `.local/docker-app/compose.yml`, frontend và bảy backend chạy trong Docker project `meetcode-app`, còn hạ tầng nằm trong project `meetcode`. Cấu hình Compose này được tạo riêng trên máy local. Với checkout mới, dùng hướng dẫn từ bước 1 ở trên. Build lại JAR theo bước 2 nếu đã đổi code backend.

```bash
# Khởi động hạ tầng, rồi khởi động frontend và backend
./scripts/dev-up.sh
docker compose -f .local/docker-app/compose.yml up -d

# Xem trạng thái và log
docker compose -f .local/docker-app/compose.yml ps -a
docker compose -f .local/docker-app/compose.yml logs --tail=80 frontend api-gateway

# Dừng ứng dụng trước, rồi dừng hạ tầng
docker compose -f .local/docker-app/compose.yml down
./scripts/dev-down.sh
```

## Cấu trúc repo

- [`frontend/`](frontend/) chứa React UI và cấu hình Vite.
- [`backend/`](backend/) chứa Maven reactor và các module service.
- [`infrastructure/`](infrastructure/) chứa Docker Compose, cấu hình khởi tạo và các sandbox image.
- [`scripts/`](scripts/) chứa lệnh setup, startup và import đề.
- [`docs/`](docs/) chứa thiết kế, hợp đồng API và tài liệu theo phase. Xem thêm [Problem API](docs/phase-03/API_CONTRACT.md), [vận hành Submission](docs/phase-04/OPERATIONS.md) và [Gateway và bảo mật](docs/phase-10/GATEWAY_AND_SECURITY.md).
