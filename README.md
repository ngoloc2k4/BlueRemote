# BlueRemote

## Bản 0.13 — Stage 1: drawer, màn hình phụ và settings đầy đủ

Theo bố cục app Bluetooth keyboard & mouse phổ biến, tự viết lại trên BlueRemote, **mọi tính năng mở khóa, không nhãn PRO**: menu ☰ mở drawer (header **BlueRemote** + nút toàn màn hình; Controls: **Mouse / Keyboard, Multimedia, PC keyboard, Numpad, Presenter**; Configuration: **Bluetooth devices**; Session giữ các thao tác cũ: Text keyboard, Hold to drag, Middle click, Scroll up/down, Stop/Restart session, Settings). Code scanner và Custom layouts là Stage 2, chưa có trong bản này (không để mục giả). Mọi màn hình có thanh trên cùng: ☰ + tiêu đề + tên thiết bị kèm trạng thái + icon bàn phím + bánh răng.

- **Multimedia**: Previous/Play-Pause/Next/Rewind/Stop/Fast-forward, Volume −/Mute/Volume + (giữ Volume để lặp) qua consumer report sẵn có, kèm Back/Home/Menu và dòng trạng thái kết nối/profile.
- **PC keyboard** là màn hình riêng dùng lại khối phím PC co vừa chiều ngang; **Numpad** gửi keypad usages (NumLock, /, *, -, +, Enter, số, dấu chấm); **Presenter**: Previous/Next slide (PageUp/PageDown), Start F5, End Esc, Black B, White W, vùng touchpad laser (vuốt + chạm click), giữ sáng màn hình.
- **Bluetooth devices**: danh sách thiết bị đã ghép đôi kèm trạng thái connected/connecting/paired, chạm để kết nối/chuyển máy (ngắt máy cũ trước rồi mới nối, tôn trọng khóa phiên), Disconnect, Stop/Restart session, Pair new device, mở cài đặt Bluetooth hệ thống.
- **Settings** là bottom sheet 4 tab **Controls / Mouse / Keyboard / Display**, mọi điều khiển đều hoạt động và được lưu: hiện/ẩn hàng media, shortcuts (Undo/Redo/Copy/Paste + mũi tên), hàng Back/Home/Menu; Air Mouse bằng gyroscope (chỉ khi đã kết nối và app ở foreground, báo rõ nếu máy không có gyroscope) + độ nhạy; bật/tắt click trên touchpad; vị trí hàng click Top/Bottom; chọn nút Left/Middle/Right; Pointer speed; Scroll bar Left/Right/Bottom (Bottom vuốt ngang); Scroll speed riêng; Invert scroll direction; Scroll momentum (vuốt cuộn có đà); Mouse Jiggler Off/30 giây/1 phút/5 phút (nhích qua-lại rất nhỏ, chỉ khi kết nối + foreground); Pen drawing mode (chạm giữ chuột trái để vẽ). Keyboard language English US / Vietnamese Telex nối với công tắc Telex sẵn có; Show text input bar Always/When keyboard is active/Never (icon bàn phím nâng thanh nhập + bàn phím hệ thống ở chế độ When; thanh nhập gửi bằng nút Send/Enter); gán nút Volume up/down (mặc định âm lượng hệ thống, hoặc scroll, PageUp/PageDown, left click, disabled — chỉ chặn khi đã đổi khỏi mặc định và app ở foreground). Display: Theme color, Design Light/Dark (mặc định Light, tương phản rõ), Tron style neon tối, Start in full screen, Screen orientation, Keep screen on, Show app over lock screen, Touch vibrations. Cài đặt cũ vẫn nằm trong sheet (tab Controls): version + **Kiểm tra cập nhật**, slow-send, HID profile, debug log/xuất log, dừng phiên.
- Descriptor không đổi so với 0.10 (media usages nằm trong dải consumer 0..0x0224 sẵn có) nên cài đè bình thường, không cần quên ghép đôi lại. Air Mouse/jiggler/presenter/media trên máy thật vẫn cần Lộc kiểm chứng.

## Bản 0.12

Thêm kiểm tra và cập nhật ngay trong app: Cài đặt → **Kiểm tra cập nhật**, app cũng tự kiểm tra khi mở (tối đa 6 giờ một lần, chọn **Để sau** thì build đó không nhắc lại). Có bản mới sẽ hiện ghi chú phát hành, bấm **Cập nhật ngay** để tải APK kèm tiến độ (hủy được), app kiểm tra kích thước, SHA-256 khi GitHub cung cấp, tên gói, số build và chữ ký khớp bản đang cài rồi mới mở trình cài đặt hệ thống; lần đầu Android sẽ xin quyền cho phép BlueRemote cài ứng dụng. Tính năng này cần repo ở chế độ public (không dùng token): số build mới nhất lấy từ chuyển hướng `releases/latest`, API GitHub chỉ bổ sung ghi chú/mã kiểm tra khi còn hạn mức. Descriptor không đổi so với 0.11 nên cài đè bình thường, không cần quên ghép đôi lại.

## Bản 0.11

Giao diện luôn sáng như màn hình mẫu kể cả khi hệ thống để chế độ tối: thanh trên cùng trắng, icon và chữ đen rõ, thanh trạng thái khớp nền. Bỏ dòng trạng thái trùng dưới tên thiết bị, sửa dòng báo "kết nối thiết bị để gửi" còn kẹt khi đã kết nối, bàn phím PC đầy đủ co vừa chiều ngang màn hình không còn phím bị cắt, nút trong Cài đặt đồng bộ kiểu Material. Descriptor không đổi so với 0.10 nên cài đè bình thường, không cần quên ghép đôi lại (chỉ khi nâng từ bản trước 0.10 mới cần).

## Bản 0.10

Màn hình **Mouse / Keyboard** theo bố cục app Bluetooth keyboard & mouse phổ biến, tự viết lại trên BlueRemote: thanh trên cùng với chọn thiết bị, banner hồng khi chưa kết nối kèm nút **Connect**, touchpad xanh đậm toàn màn hình với dải cuộn ở mép phải, hai pad click lớn, hàng **Undo / Redo / Copy / Paste** (Ctrl+Z/Y/C/V), mũi tên trái/phải, và **Back / Home / Menu** ở hàng dưới — Back dùng tự do, không khóa, không paywall.

> **Lưu ý quan trọng — bắt buộc quên ghép đôi lại:** bản này thêm consumer control report (Report ID 3) cho Back/Home/Menu vào HID descriptor. Sau khi cài, **quên ghép đôi (Unpair) ở cả hai thiết bị rồi ghép đôi lại** để máy đích nhận descriptor mới; không làm bước này Back/Home/Menu (và có thể cả chuột/bàn phím) sẽ không hoạt động đúng. Back/Home/Menu chỉ có ở profile mặc định Chuột + bàn phím; hai profile tương thích chỉ chuột/chỉ bàn phím giữ nguyên một report không số như cũ.

## Bản 0.9

Nền kết nối và điều khiển cốt lõi theo hướng tính năng của các app Bluetooth keyboard & mouse phổ biến, tự viết lại trên BlueRemote.

- Khi phiên lỗi, banner kết nối có nút **Khởi động lại phiên** ngay trên màn hình chính (dừng phiên nằm trong menu ☰ và khi bấm tên thiết bị); cấp quyền Bluetooth hoặc bật Bluetooth xong app tự tiếp tục bắt đầu phiên, không phải bấm lại.
- Thiết bị thứ hai tự kết nối vào không ghi đè máy đang điều khiển; sự kiện ngắt của máy khác không nhả phím/chuột của phiên hiện tại.
- Chạm hai ngón = click phải, chạm ba ngón = click giữa (vuốt hai ngón vẫn cuộn); click giữa cũng có trong menu ☰. Màn hình giữ sáng khi đang ở màn điều khiển.
- Nút **Gửi clipboard sang máy đích** trong màn Bàn phím (icon bàn phím ở thanh trên) gửi nội dung clipboard qua đường gửi văn bản hiện có, tôn trọng công tắc Telex.
- Cài đặt nhịp gửi chậm được lưu qua lần mở app và chỉnh được cả khi chưa có phiên; nhãn độ nhạy nói rõ gồm cả chuột và cuộn. Cài đặt hiện version/build; app có icon riêng.
- Debug log ghi trên luồng nền thay vì đồng bộ trên main thread.
- CI chạy cả cho pull request nhưng chỉ publish release từ `main`; giữ 3 release gần nhất để có bản lùi.

## Bản 0.8

Con lăn ảo bên phải touchpad: giữ ngón tay trên vùng Con lăn rồi vuốt dọc để phát các nấc cuộn, nhấc ngón dừng. Cài đặt có Đảo chiều cuộn, lưu qua lần mở app và áp dụng cho con lăn lẫn cử chỉ hai ngón. Hai ngón lấy chuyển động tâm của hai điểm chạm và gom phần dịch chuyển lẻ. Nút Cuộn lên/xuống vẫn giữ ý nghĩa theo nhãn.

Trong tab Bàn phím có ba chế độ: Soạn & gửi, Gõ trực tiếp, PC keyboard. PC keyboard ẩn ô soạn và bàn phím hệ thống, hiện luôn khối phím PC đầy đủ; bản nháp được giữ khi đổi mode. HID/SDP giữ nguyên 0.6.

## Bản 0.7 — giao diện và nhập liệu

Theme Material 3 sáng/tối; tab Touchpad/Bàn phím, cửa sổ rộng từ 600dp có hai vùng song song. Độ nhạy, nhịp gửi, profile và debug nằm trong Cài đặt. Chưa kết nối thì touchpad và nút gửi bị vô hiệu hóa. Có nút cuộn thay cho cử chỉ hai ngón.

Bàn phím mặc định **Soạn & gửi**: nhập/dán/chỉnh sửa rồi nhấn gửi, bản nháp được lưu nội bộ qua lần mở app và giữ sau khi gửi. **Gõ trực tiếp** là lựa chọn chủ động: US đợi IME commit; tiếng Việt Telex đợi kết thúc từ bằng khoảng trắng. Khi đang gửi, phần nhập mới được giữ lại để gửi tiếp lúc hàng đợi rỗng. Backspace ở ô trống gửi xóa lùi sang máy đích, có nút Enter/Backspace riêng. Mỗi phần gõ trực tiếp vừa xếp hàng có bản sao khôi phục; kiểm tra máy đích để tránh lặp phần đã nhận.

Tiến độ đếm report/phím được phát phía gửi, không xác nhận nội dung máy đích. Dừng/chuyển app sang nền hủy phần chưa gửi; bản nháp và bản sao trực tiếp vẫn còn. Modifier Ctrl/Shift/Alt/Win dùng một lần cho phím PC kế tiếp. Cả khối chữ PC cuộn ngang cùng nhau, phím F và điều hướng ít dùng được thu gọn. Giữ nguyên descriptor/SDP 0.6; nâng từ 0.6 không thay cấu hình HID.

## Bản 0.6

Sửa triệt để lỗi đảo ngược Report ID và SDP subclass:
- Hoán đổi vị trí và Report ID chuẩn trong HID Descriptor: Bàn phím là Report ID 1 (8 byte), Chuột là Report ID 2 (4 byte). Khắc phục hoàn toàn lỗi di chuyển chuột bị máy đích hiểu nhầm thành phím tắt (Alt+Tab chuyển app, Win+L khóa màn hình, 0x66 double-tap nút nguồn) và khôi phục hiển thị con trỏ chuột trên máy đích.
- Sửa subclass SDP của profile kết hợp (COMBINED) thành `0xC0` (`SUBCLASS1_COMBO`) thay vì `0` để thiết bị đích nhận diện chính xác là thiết bị kết hợp bàn phím + chuột.
- Đồng bộ ID Boot protocol (Bàn phím 1, Chuột 2) cho cả profile COMBINED và các profile đơn lẻ.
- Bật mặc định tự gửi từng từ khi nhấn dấu cách/xuống dòng trong dialog bàn phím.
- **Lưu ý quan trọng:** Cần quên ghép đôi (Unpair) ở cả hai thiết bị trước khi ghép đôi lại sau khi cài đặt bản này để máy đích cập nhật lại cấu hình SDP mới.

## Bản 0.5

Sửa ID report Bluetooth boot (chuột 2, bàn phím 1), giới hạn GET_REPORT, dừng đầu vào/ngắt kết nối khi gửi lỗi, gắn lại UI vào phiên service có sẵn, hoàn tất IME composing và xử lý dấu Telex không hợp lệ. CI kiểm tra protocol và parser; thao tác trên Xiaomi Pad vẫn cần thử máy thật.

APK mới nhất: https://github.com/ngoloc2k4/BlueRemote/releases/latest

Actions tạo release draft theo build, tải APK lên rồi tải về đối chiếu byte trước khi publish/latest. Chỉ sau khi publish thành công mới dọn các release cũ hơn 3 bản gần nhất. Không sửa tag hoặc asset của bản đang phát hành. Nếu bước xuất bản lỗi, bản cũ vẫn tải được; nếu cleanup lỗi, có thể tạm có nhiều release và lần chạy sau sẽ dọn. Workflow tuần tự, không hủy bản đang publish khi có push mới.

## Tương thích HID (0.4)

Profile mặc định chuột + bàn phím dùng report protocol, không quảng bá boot subclass cho thiết bị kết hợp. Tạm tắt report tọa độ tuyệt đối. Nếu máy đích vẫn hiểu sai, Cài đặt → Chọn profile HID → Chỉ chuột hoặc Chỉ bàn phím: mỗi profile đơn dùng report không có ID và hỗ trợ boot protocol (chuột ba byte, bàn phím tám byte). Mỗi lần đổi profile cần quên ghép đôi ở cả hai máy rồi bật phiên và ghép lại. Đây là bản sửa tương thích chưa xác nhận trên Xiaomi Pad 5 Pro.

Bật debug giữa phiên cũng chụp trạng thái/descriptor hiện tại. `localAccepted` chỉ xác nhận API phía gửi, `receiverConfirmed=unknown` luôn giữ rõ giới hạn. Xuất log dùng `BlueRemote-debug.txt` hoặc ghi đè file log cũ đã có đuôi `.log.txt`; không xóa các bản log lịch sử do người dùng đã xuất.

## Debug (0.3)

App không tự bật phiên khi khôi phục Activity. Bật Cài đặt / Debug → Ghi log, chọn/tạo thư mục `BlueRemote` ở gốc bộ nhớ trong bằng trình chọn thư mục Android. Quyền được lưu cho lần sau. Sau khi tái hiện lỗi, bấm Xuất log để ghi `/storage/emulated/0/BlueRemote/BlueRemote-debug.log` nếu chọn đúng thư mục. Log nội bộ giới hạn khoảng 512 KB, xuất ghi đè file cùng tên; không tự xuất liên tục. Log có model, trạng thái kết nối, descriptor, GET_REPORT/SET_PROTOCOL và report chuột; nội dung report bàn phím được che. Không xem `sendReport=true` là bằng chứng máy đích đã thực hiện thao tác. Cần log máy thật để xác định lỗi vuốt thành âm lượng/khóa màn hình.

Repository đã chuyển sang public từ 29/12/2026 để tính năng cập nhật trong app tải release không cần token.

## Bản 0.2

Quên ghép đôi cũ trên cả hai máy rồi ghép lại sau khi cài bản này: descriptor bổ sung chuột tọa độ tuyệt đối. Touchpad tương đối mặc định tính theo mật độ màn hình, chỉnh độ nhạy 0.25–2× và gom chuyển động mỗi 16 ms. Tọa độ tuyệt đối là thử nghiệm; dấu cộng chỉ biểu diễn vị trí gửi, HID không trả lại vị trí con trỏ thực tế. Máy đích quyết định con trỏ và cách ánh xạ khi xoay màn hình.

Bàn phím PC có F1–F12, dấu câu, Ctrl/Shift/Alt/Win và phím điều hướng. Ô văn bản nhận nhập/dán từ IME điện thoại; gửi đoạn tối đa 4.000 ký tự hoặc tự gửi từ khi nhập dấu cách/xuống dòng sau khi IME kết thúc composing. Nếu hàng đợi đang bận, nội dung được giữ trong ô để gửi lại. Có hủy gửi và nhịp 30/60 ms mỗi report; chuyển app sang nền sẽ hủy phần chưa gửi.

Gửi ASCII yêu cầu layout US và Caps Lock tắt trên máy đích. Chuyển tiếng Việt thành Telex là thử nghiệm, yêu cầu bộ gõ Telex hỗ trợ bàn phím vật lý trên máy đích. Xem trước chuỗi rồi thử một câu trước; không đảm bảo nguyên văn, nhất là chữ Anh trộn tiếng Việt, chữ hoa và quy tắc đặt dấu. Emoji và Unicode ngoài phạm vi này được từ chối trước khi gửi. Đây là chuỗi phím, không phải clipboard.

Điện thoại Android làm chuột và bàn phím Bluetooth HID cho thiết bị Android khác.

Minimum Android 8 (API 26); chức năng remote cần Android 9+ (API 28) và firmware hỗ trợ HID Device. Android 8 hiển thị giải thích giới hạn. Không cần app nhận trên máy đích có hỗ trợ chuột/bàn phím Bluetooth.

## Sử dụng

1. Cài APK từ release mới nhất (hoặc artifact của GitHub Actions) lên điện thoại làm remote. **Nâng từ bản cũ lên 0.10: quên ghép đôi ở cả hai máy rồi ghép lại** (descriptor có thêm consumer report cho Back/Home/Menu).
2. Bấm **Connect** trên banner, cấp quyền Bluetooth nếu được hỏi; nếu Bluetooth đang tắt, app mở màn hình bật Bluetooth và tự tiếp tục khi quay lại.
3. Chọn tên máy đích trong danh sách (lần sau **Connect** tự nối lại máy gần nhất), hoặc **Ghép đôi mới** rồi trên máy đích mở cài đặt Bluetooth và ghép đôi với điện thoại remote, sau đó chọn máy vừa ghép.
4. Chạm touchpad để click trái; chạm hai ngón click phải, chạm ba ngón click giữa, vuốt hai ngón hoặc dải cuộn mép phải để cuộn. Hai pad lớn dưới touchpad là click trái/phải. **Undo/Redo/Copy/Paste** gửi Ctrl+Z/Y/C/V; **Back/Home/Menu** gửi phím consumer tương ứng. Giữ chuột để kéo nằm trong menu ☰.
5. Icon bàn phím ở thanh trên mở màn **Bàn phím**: soạn & gửi, gõ trực tiếp, PC keyboard, hoặc **Gửi clipboard sang máy đích**. Tiếng Việt phụ thuộc bộ gõ Telex của máy đích khi bật công tắc Telex.
6. Bấm tên thiết bị để ngắt kết nối/dừng/khởi động lại phiên; khi phiên lỗi banner có sẵn **Khởi động lại phiên**.

## Phát triển

Build và test chỉ chạy trên GitHub Actions, không chạy local. Workflow dùng Gradle 8.11.1, JDK 17 và cache dùng lại do setup-gradle quản lý. Cache GitHub bất biến: các lần chạy khôi phục cache tương thích rồi lưu phần cập nhật; không tạo cache độc lập theo run ID.

APK release dùng khóa dev cố định qua secrets DEV_KEYSTORE_BASE64 và DEV_SIGNING_PASSWORD, alias dev. Giữ nguyên khóa và applicationId để cài cập nhật; versionCode tăng theo GITHUB_RUN_NUMBER. Khóa không được tạo lại trong CI hoặc commit. Sao lưu khóa bên ngoài repo; mất khóa sẽ mất khả năng cập nhật các bản đã cài.

HidReports mã hóa giao thức; RemoteService sở hữu kết nối và phiên; Touchpad xử lý cử chỉ; MainActivity hiển thị và gọi thao tác. Giữ các trách nhiệm nhỏ, tránh abstraction chưa có nhu cầu.

## Kiểm chứng thiết bị thật

CI kiểm tra report, hàng đợi phím, mã hóa US/Telex, lint và build; chưa xác nhận tương thích Bluetooth thực tế. Cần hai điện thoại để kiểm tra ghép đôi, click/cuộn/kéo, Ctrl và Shift, ngắt khi giữ chuột, tắt/bật Bluetooth, chuyển nền, khóa màn hình, kết nối lại và cài APK mới đè APK cũ. Firmware có thể hủy đăng ký HID khi app không còn foreground. Chưa tự kết nối lại hoặc truyền Unicode nguyên văn.
