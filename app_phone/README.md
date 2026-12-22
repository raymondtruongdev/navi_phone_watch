<div align="center">

<img src="docs/images/icon.svg" width="112" alt="GPS Mock icon">

# GPS Mock

**Vẽ route trên bản đồ, chọn tốc độ, bấm Start: vị trí của điện thoại di chuyển theo như đang đi bộ hoặc chạy xe.**

![Android](https://img.shields.io/badge/Android-8.0%2B-3DDC84?logo=android&logoColor=white)
![Kotlin](https://img.shields.io/badge/Kotlin-2.2-7F52FF?logo=kotlin&logoColor=white)
![Jetpack Compose](https://img.shields.io/badge/Jetpack%20Compose-Material%203-4285F4?logo=jetpackcompose&logoColor=white)
![MapLibre](https://img.shields.io/badge/MapLibre-11.13-396CB2)
![Version](https://img.shields.io/badge/version-1.0.0-17727A)

</div>

<table>
  <tr>
    <td align="center"><img src="docs/images/home.jpg" width="240" alt="Route trên bản đồ"><br><sub>Vẽ route bám theo đường</sub></td>
    <td align="center"><img src="docs/images/running.jpg" width="240" alt="Đang giả lập"><br><sub>Đang di chuyển theo route</sub></td>
    <td align="center"><img src="docs/images/panel.jpg" width="240" alt="Bảng điều khiển"><br><sub>Phương tiện, tốc độ, kiểu chạy</sub></td>
  </tr>
  <tr>
    <td align="center"><img src="docs/images/search.jpg" width="240" alt="Tìm kiếm"><br><sub>Tìm địa điểm, ghim đánh số</sub></td>
    <td align="center"><img src="docs/images/satellite.jpg" width="240" alt="Vệ tinh"><br><sub>Bản đồ vệ tinh</sub></td>
    <td align="center"><img src="docs/images/layers.jpg" width="240" alt="Loại bản đồ"><br><sub>Ba loại bản đồ</sub></td>
  </tr>
</table>

## Tính năng

- **Hai chế độ:** mặc định là bản đồ thường: tìm địa điểm, xem đường đi (đi bộ, xe máy, ô tô, có tuyến thay thế) và được dẫn đường bằng GPS thật, với biểu ngữ chỉ dẫn rẽ, giờ đến, tên đường, tự tính lại khi đi lệch. Chế độ giả lập bật bằng nút gạt "Giả lập" dưới thanh tìm kiếm (luôn hiện, chuyển màu cam khi bật); các tính năng bên dưới thuộc chế độ này.
- **Chỉ dẫn rẽ khi giả lập:** route chạy giả lập cũng hiện biểu ngữ rẽ và thanh giờ đến như dẫn đường thật.
- **Vẽ route:** chạm để thêm điểm, kéo để di chuyển, chạm vào điểm để xoá, kéo đường xanh để đi đường khác, có hoàn tác.
- **Phương tiện:** đi bộ, mô tô, ô tô, mỗi loại tìm đường riêng. Tốc độ chỉnh từ 1 đến 120 km/h, đổi được khi đang chạy.
- **Kiểu chạy:** một lượt, lặp lại, khứ hồi. Tuỳ chọn thêm sai số GPS và bản đồ bám theo vị trí.
- **Chạy nền:** tạm dừng, tiếp tục, dừng ngay trên thanh thông báo.
- **Tìm kiếm địa điểm**, **lưu route** theo tên, **ba loại bản đồ**.
- **Màn hình thiết lập** dẫn tới từng trang cài đặt cần bật.

## Công nghệ

| Phần | Sử dụng |
|---|---|
| Ngôn ngữ, giao diện | Kotlin 2.2.21, Jetpack Compose (BOM 2025.12.00), Material 3 |
| Hiển thị bản đồ | [MapLibre Native Android](https://maplibre.org/) 11.13.5 |
| Vị trí | Android `LocationManager` (test provider), Google Play Services Location 21.3.0 |
| Build | Android Gradle Plugin 8.13.2, Gradle 8.13, R8 |
| SDK | `minSdk` 26, `targetSdk` 36 |
| Kiểm thử | JUnit 4 cho phần tính toán route, polyline, tìm kiếm |

### Dữ liệu và dịch vụ

Tất cả đều miễn phí và không cần API key.

| Chức năng | Dịch vụ |
|---|---|
| Bản đồ Mặc định, Giao thông | Vector tile của [OpenFreeMap](https://openfreemap.org/) (dữ liệu OpenStreetMap), style tự viết |
| Bản đồ Vệ tinh | Ảnh Esri World Imagery, tên đường lấy từ OpenFreeMap |
| Tìm đường đi bộ, ô tô | OSRM tại `routing.openstreetmap.de` |
| Tìm đường mô tô | Valhalla (`motor_scooter`) tại `valhalla1.openstreetmap.de` |
| Tìm địa điểm | [Photon](https://photon.komoot.io/) của Komoot |

## Tìm kiếm hoạt động thế nào

1. Chỉ gửi yêu cầu khi bấm Tìm, không gửi theo từng phím, để không làm tải dịch vụ dùng chung.
2. Gửi từ khoá kèm tâm vùng bản đồ đang xem để ưu tiên kết quả quanh đó.
3. Lọc kết quả theo từ đầu tiên của từ khoá, không phân biệt dấu (`mien` khớp `Miền`).
4. Không có gì khớp thì bỏ từ cuối và tìm lại, ví dụ `thiso small` thành `thiso`.
5. Xếp từ gần đến xa. Mỗi dòng có số thứ tự, tên, địa chỉ và khoảng cách.
6. Ghim đánh số tương ứng hiện trên bản đồ. Chọn một kết quả thì các ghim khác ẩn đi, chạm vào ghim còn lại để thêm vào route.

## Tối ưu tải bản đồ

| Giải pháp | Mục đích |
|---|---|
| Tăng cache tile từ 50 MB lên 300 MB | Vùng đã xem hiện lại ngay, đỡ tải lại |
| Dùng vector tile cho bản đồ đường | Một nguồn dữ liệu cho mọi lớp, phóng to vẫn nét |
| Tên trên ảnh vệ tinh vẽ từ vector tile, không dùng thêm lớp ảnh | Ít request hơn, bản đồ hiện sớm hơn |
| Địa điểm (POI) hiện dần ở zoom 16 và 17.5, số nhà từ zoom 18 | Giảm số nhãn phải sắp xếp khi zoom |
| Toà nhà chỉ vẽ từ zoom 15, không viền, không khử răng cưa | Giảm việc vẽ ở khu đông đúc |
| Đường nhỏ không bo tròn đầu và góc nối | Ít hình học hơn |
| Nhớ vị trí và mức zoom lần trước | Mở app là về đúng chỗ, dùng được cache |

Các giải pháp trên chưa được đo bằng benchmark. Ảnh vệ tinh vẫn tải chậm hơn Google Maps.

## Vấn đề đã gặp và cách giải quyết

| Vấn đề | Cách giải quyết |
|---|---|
| App khác thấy vị trí nhảy qua lại giữa thật và giả | Giả cả ba provider `gps`, `network`, `fused` và bật mock mode cho Google Fused Location |
| Xiaomi / HyperOS đóng băng app khi chuyển sang app khác | Foreground service, wake lock, hướng dẫn bật No restrictions và Autostart |
| Một số ROM không trả vị trí qua Google | Hỏi thêm các provider của Android |
| Sai số ngẫu nhiên làm điểm vị trí nhảy giật | Dùng nhiễu có tương quan, vị trí trôi nhẹ một, hai mét |
| Tới đích thì máy quay về vị trí thật | Tiếp tục gửi vị trí cuối cho đến khi bấm Dừng |
| Bản release không vẽ route và ghim | Thêm luật R8 giữ lại lớp GeoJSON của MapLibre |

## Cài đặt và sử dụng

### Cài APK

Tải `gps-mock-v<version>-release.apk` ở trang [Releases](../../releases) rồi cài lên máy.

### Thiết lập trên máy (một lần)

Lần mở đầu tiên app hiện màn hình thiết lập với nút mở từng trang cài đặt.

<img src="docs/images/setup.jpg" width="240" alt="Màn hình thiết lập">

Làm tay thì:

1. Bật Developer options: Settings > About phone, chạm 7 lần vào Build number.
2. Developer options > Select mock location app > GPS Mock.

Với emulator hoặc máy cắm USB, có thể thay bước 2 bằng:

    adb shell appops set com.raymondtruong.gpsmock android:mock_location allow

**Xiaomi / HyperOS:** bật thêm Battery saver > No restrictions, Autostart, và khoá app trong danh sách app gần đây.

### Cách dùng

**Dẫn đường bằng GPS thật (bản đồ thường):** tìm địa điểm hoặc nhấn giữ bản đồ, bấm Đường đi, chọn phương tiện và tuyến, rồi bấm Bắt đầu. Bấm X trên thanh dưới để kết thúc. Cần quyền vị trí; không cần cấu hình mock location.

**Giả lập vị trí:** gạt nút "Giả lập" dưới thanh tìm kiếm (lần đầu sẽ qua màn hình thiết lập). Gạt lại để thoát, sau khi đã dừng giả lập.

1. Chạm bản đồ để thêm các điểm, hoặc tìm địa điểm rồi chạm vào ghim. Nhấn giữ để chọn một chỗ và đặt làm vị trí giả.
2. Mở tab Route, chọn phương tiện và tốc độ.
3. Bấm ▶ để bắt đầu. Bấm Dừng để trả lại vị trí thật.

## Phát triển

    export JAVA_HOME="/Applications/Android Studio.app/Contents/jbr/Contents/Home"
    ./gradlew :app:installDebug          # cần điện thoại hoặc emulator đang kết nối
    ./gradlew :app:testDebugUnitTest

Hoặc mở thư mục này bằng Android Studio và bấm Run.

### Cấu trúc mã nguồn

    app/src/main/java/dev/gpsmock/
    ├── core/   tính toán thuần Kotlin: khoảng cách, route, polyline, tìm kiếm
    ├── data/   gọi dịch vụ tìm đường, tìm kiếm và lưu route
    ├── sim/    foreground service và mock location
    └── ui/     màn hình Compose và bản đồ

### Bản release

    ./gradlew :app:assembleRelease       # app/build/outputs/apk/release/gps-mock-v<version>-release.apk

Khoá ký nằm ngoài repo: `~/.android/gpsmock-release.jks`, mật khẩu trong `~/.android/gpsmock-release.properties` (`storeFile`, `keyAlias`, `password`). Hãy sao lưu cả hai file: mất khoá thì không cập nhật đè được bản đã cài.

Bản release ký khác khoá với bản debug, nên phải gỡ bản debug trước khi cài (mất route đã lưu).

## Lưu ý

- App dùng để phát triển và kiểm thử. Hãy tuân thủ điều khoản của ứng dụng khác khi dùng vị trí giả.
- Các dịch vụ bản đồ công cộng chỉ phù hợp dùng cá nhân và không đảm bảo luôn hoạt động.
- Bản quyền dữ liệu bản đồ: © [OpenStreetMap contributors](https://www.openstreetmap.org/copyright), OpenFreeMap, OpenMapTiles. Ảnh vệ tinh © Esri, Maxar, Earthstar Geographics.
