package com.crisp.app

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.provider.MediaStore
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/*
 * Bản cuối: app không mở camera nữa, chỉ hiện lời nhắn này.
 * Muốn sửa lời thì sửa ở đây (TITLE, BODY, SIGN).
 */
private const val TITLE = "Crisp dừng lại ở đây"

private val BODY = listOf(
    "Mình quyết định không làm tiếp Crisp nữa. Từ bản này app sẽ không mở camera, và sau bản này cũng không còn bản cập nhật nào.",
    "Nói thật là lúc bắt đầu mình chỉ định làm một cái app chụp ảnh cho bản thân dùng. Làm mãi thành ra có khử nhiễu, có chụp đêm, có cả cái dấu kính lỏng mà mình sửa đi sửa lại không biết bao nhiêu lần.",
    "Cảm ơn bạn đã cài và dùng nó, dù là dùng mỗi ngày hay chỉ mở thử vài lần. Có người dùng là mình vui rồi.",
    "Ảnh bạn đã chụp vẫn còn nguyên trong máy, ở thư mục Pictures/Crisp. Mở app Ảnh hoặc Thư viện là thấy. Gỡ Crisp đi cũng không mất ảnh."
)

private const val SIGN = "Nghung"

@Composable
fun FarewellScreen() {
    val ctx = LocalContext.current
    Column(
        Modifier.fillMaxSize().background(Bg).systemBarsPadding()
            .verticalScroll(rememberScrollState()).padding(horizontal = 28.dp, vertical = 40.dp)
    ) {
        Spacer(Modifier.height(24.dp))
        Text(TITLE, color = Ice, fontSize = 26.sp, fontWeight = FontWeight.SemiBold, lineHeight = 32.sp)
        Spacer(Modifier.height(24.dp))
        BODY.forEach {
            Text(it, color = Ice.copy(alpha = 0.86f), fontSize = 16.sp, lineHeight = 24.sp)
            Spacer(Modifier.height(16.dp))
        }
        Spacer(Modifier.height(4.dp))
        Text(SIGN, color = Gold, fontSize = 16.sp)
        Spacer(Modifier.height(40.dp))

        Button(
            onClick = {
                try {
                    ctx.startActivity(Intent(Intent.ACTION_VIEW, MediaStore.Images.Media.EXTERNAL_CONTENT_URI)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                } catch (e: Exception) {
                    android.widget.Toast.makeText(ctx, "Mở app Ảnh trên máy, vào thư mục Crisp", android.widget.Toast.LENGTH_LONG).show()
                }
            },
            modifier = Modifier.fillMaxWidth().height(50.dp).clip(RoundedCornerShape(14.dp)),
            colors = ButtonDefaults.buttonColors(containerColor = Gold, contentColor = Bg)
        ) { Text("Xem ảnh đã chụp", fontSize = 15.sp) }
        Spacer(Modifier.height(12.dp))
        OutlinedButton(
            onClick = {
                try {
                    ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${ctx.packageName}"))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                } catch (e: Exception) { }
            },
            modifier = Modifier.fillMaxWidth().height(50.dp)
        ) { Text("Gỡ app", color = Ice, fontSize = 15.sp) }
        Spacer(Modifier.height(4.dp))
        TextButton(onClick = { (ctx as? Activity)?.finish() }, modifier = Modifier.fillMaxWidth()) {
            Text("Đóng", color = Dim, fontSize = 15.sp)
        }
    }
}
