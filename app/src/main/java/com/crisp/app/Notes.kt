package com.crisp.app

import androidx.compose.ui.graphics.Color
import java.text.Normalizer

/** Nhóm thay đổi hiển thị trong màn Cập nhật. */
enum class Cat(val title: String, val color: Color) {
    SECURITY("Bảo mật", Color(0xFF34C759)),
    PERF("Hiệu năng", Color(0xFFFF9F0A)),
    EFFICIENCY("Hiệu suất", Color(0xFF5E5CE6)),
    FIX("Sửa lỗi", Color(0xFFFF453A)),
    UI("Giao diện", Color(0xFF0A84FF)),
    PHOTO("Ảnh", Color(0xFFBF5AF2)),
    CAMERA("Chụp", Color(0xFF30B0C7)),
    OTHER("Khác", Color(0xFF8E8E93))
}

data class Change(val cat: Cat, val text: String, val major: Boolean)

object Notes {
    private fun key(s: String): String =
        Normalizer.normalize(s.trim().lowercase(), Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "").replace('đ', 'd')

    private fun catOf(label: String): Cat = when (key(label)) {
        "bao mat", "an toan" -> Cat.SECURITY
        "hieu nang", "toc do" -> Cat.PERF
        "hieu suat", "pin", "bo nho", "dung luong" -> Cat.EFFICIENCY
        "sua loi", "loi" -> Cat.FIX
        "giao dien" -> Cat.UI
        "anh", "dem" -> Cat.PHOTO
        "chup" -> Cat.CAMERA
        else -> Cat.OTHER
    }

    /** Đọc ghi chú dạng "- Nhãn: nội dung". Dòng bắt đầu bằng ★ là thay đổi lớn. */
    fun parse(notes: String): List<Change> = (if ('\n' !in notes) notes.replace(" - ", "\n- ") else notes).lines().map { it.trim() }.filter { it.startsWith("-") }.map { raw ->
        var t = raw.removePrefix("-").trim()
        val major = t.startsWith("★") || t.startsWith("!")
        t = t.removePrefix("★").removePrefix("!").trim()
        val i = t.indexOf(':')
        if (i in 1..14) Change(catOf(t.substring(0, i)), t.substring(i + 1).trim(), major)
        else Change(Cat.OTHER, t, major)
    }.filter { it.text.isNotEmpty() }

    /** Điểm nổi bật: các mục đánh dấu ★, nếu không có thì 3 mục đầu. */
    fun highlights(list: List<Change>): List<Change> =
        list.filter { it.major }.ifEmpty { list.take(3) }

    /** 2026-12-10 → 10/12/2026 */
    fun dmy(d: String): String {
        val p = d.split("-")
        return if (p.size == 3) "${p[2]}/${p[1]}/${p[0]}" else d
    }
}
