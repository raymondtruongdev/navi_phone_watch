# Navi Phone → Watch

Dẫn đường trên điện thoại Android, hiển thị bản đồ + chỉ dẫn rẽ trên đồng hồ Amazfit Active 2.

```
App Android (app_phone)                       Zepp app (điện thoại)            Watch
 NavigationService / MockLocationService ─►   side-service (app-side/index.js)  page/navi
 WatchFeed  ──► HTTP 127.0.0.1:8765  ◄─fetch─┘        └──── BLE ────► canvas vẽ map
   /state  (mỗi ~0.8s: vị trí, hướng, rẽ tiếp, tốc độ, ETA)
   /map    (khi `mid` đổi: đường quanh đây + route, mét so với anchor)
```

Watch không vẽ được map thật nên phone gửi **vector** (đường lấy từ lớp `roads` của MapLibre đang hiển thị + route),
watch xoay theo hướng đi (heading-up) và vẽ bằng canvas.

## app_phone
Copy từ `gps_mock`, applicationId `com.raymondtruong.naviwatch`. Thêm package `dev.gpsmock.watch`
(`WatchFeed`, `WatchServer`), hook trong `RouteMap.showPosition`, `NavState.speed`.

    export JAVA_HOME="/Applications/Android Studio.app/Contents/jbr/Contents/Home"
    ./gradlew :app:installDebug :app:testDebugUnitTest

Kiểm tra server: `adb forward tcp:8765 tcp:8765 && curl localhost:8765/state`

## app_watch_amazfit
    npm install && zeus build      # ra dist/*.zab
    zeus preview                   # hoặc chạy trong simulator

Simulator: chạy `adb forward tcp:8765 tcp:8765` để side-service (chạy trên Mac) tới được emulator.
Máy thật: cài app Zepp cùng điện thoại, bật chạy nền cho Zepp. Có thể đổi địa chỉ trong trang Settings của app.

## Đã kiểm chứng (simulator Active 2 + emulator Android)
- Phone dẫn đường thật (GPS giả bằng `adb emu geo fix`) → `/state`, `/map` → side-service → watch vẽ route, đường, công viên, nước, mũi tên rẽ, khoảng cách, tên đường, ETA.
- Canvas: độ dày nét đặt bằng `canvas.setPaint({color, line_width})`, **không** truyền `line_width` vào `drawLine`.
- Đoạn đường dài cắt qua màn hình phải test bằng khung bao, không chỉ xét 2 đầu mút.

## Chưa kiểm chứng
- Máy thật: Zepp app trên Android có cho HTTP cleartext tới 127.0.0.1 hay không. Nếu bị chặn cần đổi kênh (vd. relay HTTPS).
- Bản đồ watch vẽ nền, công viên, nước, 3 loại đường (lấy từ các lớp `street/main/highway-fill`, `park`, `green`, `water` của style phone) và route. Chưa có tòa nhà, tên đường, mũi tên một chiều, biển giới hạn tốc độ.
- Roads chỉ có khi app phone đang mở ở màn hình dẫn đường (lấy từ map đang render); ở nền chỉ có route.
- Tốc độ = 0 trên emulator vì `geo fix` không kèm tốc độ.
