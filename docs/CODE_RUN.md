# Chạy thử code trong trang bài tập

Đăng nhập, mở một bài đã publish và chọn Python, C++ hoặc Java. Viết chương trình đọc stdin và in stdout. Chọn ví dụ công khai hoặc nhập stdin riêng trong **Test your code**, rồi bấm **Run code**. Với stdin riêng, bật **Compare with expected output** để kiểm tra kết quả. Nếu cần so sánh với stdout rỗng, bật ô này và để trống trường expected output.

Kết quả hiển thị stdout, trạng thái so sánh hoặc lỗi chạy và thời gian/bộ nhớ khi sandbox đo được. **Submit solution** là thao tác riêng để chấm toàn bộ test case. Lượt chạy thử không ghi vào lịch sử nộp bài, không cập nhật Elo và không phát sự kiện chấm bài.

## Cấu hình local

Chuẩn bị judge Linux và runner image theo [runbook Evaluation](phase-05/RUNBOOK.md). Dùng cùng Evaluation Service cho chấm bài và chạy thử. Build lại Problem Service, Evaluation Service và Gateway sau khi cập nhật code.

- Thêm `EVALUATION_PREVIEW_ENABLED=true` vào `backend/evaluation-service/.env` và chạy `./scripts/init-auth-env.sh` để cấu hình thông tin JWT và tạo bản sao **public key**. Evaluation Service cũng cần `EVALUATION_ENABLED=true` khi khởi động.
- Thêm `EVALUATION_PREVIEW_ROUTES_ENABLED=true` và `EVALUATION_SERVICE_URL=http://127.0.0.1:8084` vào `backend/api-gateway/.env` nếu Gateway và Evaluation Service đều chạy trên host. Nếu Gateway chạy trong container, đặt URL bằng địa chỉ riêng mà container có thể truy cập và mount public key nếu Evaluation Service cũng chạy trong container.
- Giữ `GATEWAY_RATE_LIMIT_ENABLED=true` để dùng quota Redis. `GATEWAY_CODE_RUNS_PER_MINUTE` mặc định là 10 lượt mỗi phút mỗi tài khoản.
- Dùng `VITE_DEMO_FEATURES=false` và `VITE_SUBMISSION_MODE=evaluation` trong `frontend/.env`. Khởi động lại các service đã đổi code hoặc cấu hình và tải lại trang bài tập.

## Hợp đồng và giới hạn

`POST /api/v1/code-runs` yêu cầu bearer token có role USER hoặc ADMIN. Cả Gateway và Evaluation Service đều xác minh token. Request gửi `problemId`, `problemVersion`, `language`, `sourceCode` và một trong hai dạng dưới đây.

- Ví dụ công khai gửi `exampleIndex` (bắt đầu từ 0). Evaluation Service lấy metadata chứa các ví dụ công khai của phiên bản đang publish từ Problem Service bằng thông tin xác thực nội bộ và xác minh hash của artifact được chọn.
- Test riêng gửi `stdin` và tùy chọn `expectedOutput`. Nếu bỏ `expectedOutput`, API trả stdout và trạng thái chạy, với `verdict` vắng mặt khi tiến trình kết thúc thành công.

Lượt chạy sử dụng giới hạn thời gian, bộ nhớ và chế độ so sánh của phiên bản đề. Sandbox dùng chung số slot với worker chấm bài. Khi hết slot, API trả 429 với `Retry-After`. Nếu phiên bản ở editor đã cũ, API trả 409. Code, stdin riêng và expected output riêng mỗi trường tối đa 64 KiB UTF-8. Body JSON tối đa 512 KiB và API hiển thị tối đa 16 KiB stdout. Cả hai service nội bộ nên nằm trên mạng riêng.
