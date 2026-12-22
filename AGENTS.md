# Quy ước cho AI agent

## 1. Git

1.1. Khi commit, **không** ghi co-author (không thêm dòng `Co-Authored-By: ...`).

1.2. Không thêm chú thích do AI tạo (ví dụ "Generated with ...") vào commit message hay mô tả pull request.

1.3. Chỉ commit khi người dùng bảo, chỉ push khi người dùng bảo.

1.4. Tag và version:
- 1.4.1. Giữ nguyên tag và version hiện tại.
- 1.4.2. Chỉ tạo tag mới hoặc đổi số version khi người dùng cho phép.

## 2. Chạy watch simulator (Amazfit Active 2)

2.1. Mở simulator bằng lệnh (cần mật khẩu sudo, agent không tự nhập được nên nhờ người dùng chạy):

    cd /Applications/simulator.app/Contents/MacOS && sudo -s ./simulator

2.2. Trong cửa sổ simulator: chọn thiết bị Amazfit Active 2, bấm **Emulator** cho đến khi đồng hồ ảo hiện lên.

2.3. Kiểm tra kết nối: `zeus status` phải báo `simulator connect status: connected`.

2.4. Cài app lên simulator, chạy trong `app_watch_amazfit/`:
- 2.4.1. `zeus build` để build ra `.zab`.
- 2.4.2. `zeus install --path .` hoặc `zeus dev`.

2.5. Simulator chạy side-service trên Mac, nên cần chuyển cổng tới emulator Android: `adb forward tcp:8765 tcp:8765`.

## 3. Chạy app phone (Android)

3.1. Build và test, chạy trong `app_phone/`:

    export JAVA_HOME="/Applications/Android Studio.app/Contents/jbr/Contents/Home"
    ./gradlew :app:assembleDebug :app:testDebugUnitTest

3.2. Cài lên emulator: `adb -s emulator-5554 install -r app/build/outputs/apk/debug/navi-watch-v1.0.0-debug.apk`.

3.3. Kiểm tra server cho watch: `curl localhost:8765/state` (sau `adb forward`).

## 4. Cách làm việc

4.1. Trả lời bằng tiếng Việt.

4.2. Không sửa các thư mục tham khảo `gps_mock` và `zepp_navigation`; code mới chỉ sửa trong project này.

4.3. Kiến trúc và phần chưa kiểm chứng xem [README.md](README.md).
