package com.gatcha.log.ui.theme

import kotlin.math.pow

/**
 * 글자용 짙은 게임색 — 게임색을 검정 쪽으로 섞어 [background] 대비 4.5 이상이 될 때까지 어둡게 한다(11/30 QA).
 *
 * 게임색 원색은 흰 바탕에서 글자 대비가 모자란다(젠레스 #F5A623 2.03 · 원신 #4F8EF7 3.21).
 * 섞는 양은 **최소 35%** 에서 시작해 5% 씩 늘린다 — 원색이 이미 대비를 넘어도 35% 는 섞어 결이 같게 한다.
 * 게임색 **글자**와 게임색 **채움 뱃지 바탕**(흰 글자)에 쓴다. 진행 막대처럼 글자가 아닌 면은 원색 그대로 둔다.
 * Android · iOS 가 같은 값을 쓰도록 여기 한 벌만 둔다.
 *
 * @param argb 게임색(0xAARRGGBB). 알파는 무시하고 불투명으로 본다.
 * @param background 글자가 얹히는 면(기본 흰색). 게임색을 섞은 카드 면이면 그 색을 준다.
 */
fun readableTextArgb(argb: Long, background: Long = 0xFFFFFFFFL): Long {
    for (step in 7..20) {
        val c = mixArgb(argb, 0xFF000000L, step * 0.05)
        if (contrastRatio(c, background) >= 4.5) return c
    }
    return 0xFF000000L
}

/** 두 색을 [t] 만큼 섞는다(0 = a, 1 = b) — 결과는 불투명. */
fun mixArgb(a: Long, b: Long, t: Double): Long {
    fun ch(c: Long, shift: Int) = ((c shr shift) and 0xFF).toDouble()
    fun mix(shift: Int) = (ch(a, shift) + (ch(b, shift) - ch(a, shift)) * t).let { kotlin.math.round(it).toLong().coerceIn(0, 255) }
    return (0xFFL shl 24) or (mix(16) shl 16) or (mix(8) shl 8) or mix(0)
}

/** WCAG 대비 — (밝은 쪽 + 0.05) / (어두운 쪽 + 0.05). */
fun contrastRatio(a: Long, b: Long): Double {
    val la = relativeLuminance(a)
    val lb = relativeLuminance(b)
    return (maxOf(la, lb) + 0.05) / (minOf(la, lb) + 0.05)
}

private fun relativeLuminance(argb: Long): Double {
    fun lin(shift: Int): Double {
        val s = ((argb shr shift) and 0xFF) / 255.0
        return if (s <= 0.03928) s / 12.92 else ((s + 0.055) / 1.055).pow(2.4)
    }
    return 0.2126 * lin(16) + 0.7152 * lin(8) + 0.0722 * lin(0)
}
