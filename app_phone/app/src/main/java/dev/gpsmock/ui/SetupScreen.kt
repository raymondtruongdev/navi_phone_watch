package dev.gpsmock.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

@Composable
fun SetupScreen(items: List<SetupItem>, onGrant: (Step) -> Unit, onContinue: () -> Unit, onBack: () -> Unit) {
    val ready = items.none { it.required && it.done != true }
    AppTheme {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.safeDrawingPadding().padding(16.dp)) {
                Text("Thiết lập chế độ giả lập", style = MaterialTheme.typography.headlineSmall)
                Text("Bấm từng nút, bật quyền trong cài đặt rồi quay lại đây.", Modifier.padding(vertical = 8.dp))
                Column(
                    Modifier.weight(1f).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items.forEach { SetupCard(it) { onGrant(it.step) } }
                }
                Button(onClick = onContinue, enabled = ready, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
                    Text(if (ready) "Vào chế độ giả lập" else "Cần làm đủ các mục bắt buộc")
                }
                OutlinedButton(onClick = onBack, modifier = Modifier.fillMaxWidth()) { Text("Quay lại bản đồ thường") }
            }
        }
    }
}

@Composable
private fun SetupCard(item: SetupItem, onClick: () -> Unit) {
    val (title, help) = describe(item.step)
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                Text(
                    when {
                        item.done == true -> "✓ Đã bật"
                        item.done == null -> "Tự kiểm tra"
                        item.required -> "Bắt buộc"
                        else -> "Nên bật"
                    },
                    color = when {
                        item.done == true -> Color(0xFF2E7D32)
                        item.done == false && item.required -> MaterialTheme.colorScheme.error
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    style = MaterialTheme.typography.labelLarge,
                )
            }
            Text(help, Modifier.padding(vertical = 4.dp), style = MaterialTheme.typography.bodyMedium)
            if (item.done != true) OutlinedButton(onClick) { Text("Mở cài đặt") }
        }
    }
}

private fun describe(step: Step): Pair<String, String> = when (step) {
    Step.LOCATION -> "Quyền vị trí" to "Chọn \"Cho phép khi dùng app\" với vị trí chính xác."
    Step.NOTIFICATIONS -> "Thông báo" to "Để tạm dừng hoặc dừng giả lập ngay trên thanh thông báo."
    Step.DEVELOPER -> "Developer options" to
        "Trong About phone, chạm 7 lần vào Build number (máy Xiaomi: OS version)."
    Step.MOCK_APP -> "Mock location app" to
        "Trong Developer options, chọn \"Select mock location app\" > Navi Watch."
    Step.BATTERY -> "Không giới hạn pin" to
        if (Setup.isXiaomi) {
            "Vào \"Battery saver\" > chọn \"No restrictions\", nếu không hệ thống sẽ đóng băng app khi bạn mở app khác."
        } else {
            "Để vị trí giả vẫn cập nhật khi bạn mở app khác."
        }
    Step.AUTOSTART -> "Autostart" to "Bật Navi Watch trong danh sách Autostart."
}
