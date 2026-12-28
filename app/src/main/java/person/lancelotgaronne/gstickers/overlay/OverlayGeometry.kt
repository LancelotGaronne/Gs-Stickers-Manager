package person.lancelotgaronne.gstickers.overlay

/** 悬浮气泡的坐标计算，抽成纯逻辑便于测试。 */
internal object OverlayGeometry {

    fun visibleX(rightDocked: Boolean, screenWidth: Int, bubbleSize: Int): Int =
        if (rightDocked) screenWidth - bubbleSize else 0

    fun hiddenX(rightDocked: Boolean, screenWidth: Int, bubbleSize: Int): Int =
        if (rightDocked) screenWidth - bubbleSize / 5 else -(bubbleSize * 4) / 5

    fun clampY(y: Int, screenHeight: Int, bubbleSize: Int): Int =
        y.coerceIn(0, (screenHeight - bubbleSize).coerceAtLeast(0))

    fun isOutsideScreen(
        x: Int,
        y: Int,
        screenWidth: Int,
        screenHeight: Int,
        bubbleSize: Int,
    ): Boolean = x < 0 || y < 0 ||
        x + bubbleSize > screenWidth || y + bubbleSize > screenHeight

    fun sideIsRight(x: Int, screenWidth: Int, bubbleSize: Int): Boolean =
        x + bubbleSize / 2f >= screenWidth / 2f
}
