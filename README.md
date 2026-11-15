# BlueRemote

Điện thoại Android làm chuột và bàn phím Bluetooth HID cho thiết bị Android khác.

Minimum Android 8 (API 26); chức năng remote cần Android 9+ (API 28) và firmware hỗ trợ HID Device. Android 8 hiển thị giải thích giới hạn. Không cần app nhận trên máy đích có hỗ trợ chuột/bàn phím Bluetooth.

## Sử dụng

1. Cài APK từ artifact của GitHub Actions lên điện thoại làm remote.
2. Bật Bluetooth, chọn **Bật phiên**, cấp quyền, nhấn lại Bật phiên nếu vừa cấp quyền hoặc bật Bluetooth.
3. Chọn **Ghép đôi**. Trên Android đích, mở cài đặt Bluetooth và ghép đôi với điện thoại remote.
4. Chọn **Kết nối** và tên máy đích. Chạm touchpad để click; hai ngón để cuộn. Bật giữ chuột để kéo, tắt để thả.
5. Dùng bàn phím US hoặc phím điều hướng. Tiếng Việt phụ thuộc bộ gõ máy đích.
6. Chọn **Dừng** để kết thúc phiên. Sau khi Bluetooth tắt hoặc HID bị hủy đăng ký, dừng rồi bật lại phiên.

## Phát triển

Build và test chỉ chạy trên GitHub Actions, không chạy local. Workflow dùng Gradle 8.11.1, JDK 17 và cache dùng lại do setup-gradle quản lý. Cache GitHub bất biến: các lần chạy khôi phục cache tương thích rồi lưu phần cập nhật; không tạo cache độc lập theo run ID.

APK release dùng khóa dev cố định qua secrets DEV_KEYSTORE_BASE64 và DEV_SIGNING_PASSWORD, alias dev. Giữ nguyên khóa và applicationId để cài cập nhật; versionCode tăng theo GITHUB_RUN_NUMBER. Khóa không được tạo lại trong CI hoặc commit. Sao lưu khóa bên ngoài repo; mất khóa sẽ mất khả năng cập nhật các bản đã cài.

HidReports mã hóa giao thức; RemoteService sở hữu kết nối và phiên; Touchpad xử lý cử chỉ; MainActivity hiển thị và gọi thao tác. Giữ các trách nhiệm nhỏ, tránh abstraction chưa có nhu cầu.

## Kiểm chứng thiết bị thật

CI kiểm tra report, lint và build; chưa xác nhận tương thích Bluetooth thực tế. Cần hai điện thoại để kiểm tra ghép đôi, click/cuộn/kéo, Ctrl và Shift, ngắt khi giữ chuột, tắt/bật Bluetooth, chuyển nền, khóa màn hình, kết nối lại và cài APK mới đè APK cũ. Firmware có thể hủy đăng ký HID khi app không còn foreground. Bản đầu chưa tự kết nối lại hoặc nhập Unicode từ IME.
