package app.komnibus.engine.reader

enum class HardwareKeyAction {
    NEXT,
    PREV,
    TOGGLE_HUD,
    NONE,
}

/**
 * Pure-Kotlin mapper for Bluetooth page-turners, keyboards, D-pads, gamepads, and volume keys.
 * Uses Android KeyEvent integer constants directly so it is 100% JVM unit-testable.
 */
object ReaderHardwareKeyMapper {
    const val KEYCODE_DPAD_UP = 19
    const val KEYCODE_DPAD_DOWN = 20
    const val KEYCODE_DPAD_LEFT = 21
    const val KEYCODE_DPAD_RIGHT = 22
    const val KEYCODE_DPAD_CENTER = 23
    const val KEYCODE_VOLUME_UP = 24
    const val KEYCODE_VOLUME_DOWN = 25
    const val KEYCODE_SPACE = 62
    const val KEYCODE_ENTER = 66
    const val KEYCODE_MENU = 82
    const val KEYCODE_MEDIA_NEXT = 87
    const val KEYCODE_MEDIA_PREVIOUS = 88
    const val KEYCODE_PAGE_UP = 92
    const val KEYCODE_PAGE_DOWN = 93
    const val KEYCODE_BUTTON_A = 96
    const val KEYCODE_BUTTON_B = 97
    const val KEYCODE_BUTTON_L1 = 102
    const val KEYCODE_BUTTON_R1 = 103

    fun mapKeyCode(
        nativeKeyCode: Int,
        isRtl: Boolean,
        volumeKeyNavEnabled: Boolean,
        hardwareKeyNavEnabled: Boolean,
        invertDirection: Boolean = false,
    ): HardwareKeyAction {
        val raw = when (nativeKeyCode) {
            KEYCODE_VOLUME_DOWN -> if (volumeKeyNavEnabled) HardwareKeyAction.NEXT else HardwareKeyAction.NONE
            KEYCODE_VOLUME_UP -> if (volumeKeyNavEnabled) HardwareKeyAction.PREV else HardwareKeyAction.NONE
            else -> if (!hardwareKeyNavEnabled) {
                HardwareKeyAction.NONE
            } else {
                when (nativeKeyCode) {
                    KEYCODE_DPAD_RIGHT -> if (isRtl) HardwareKeyAction.PREV else HardwareKeyAction.NEXT
                    KEYCODE_DPAD_LEFT -> if (isRtl) HardwareKeyAction.NEXT else HardwareKeyAction.PREV
                    KEYCODE_DPAD_DOWN,
                    KEYCODE_PAGE_DOWN,
                    KEYCODE_SPACE,
                    KEYCODE_BUTTON_R1,
                    KEYCODE_BUTTON_A,
                    KEYCODE_MEDIA_NEXT,
                    -> HardwareKeyAction.NEXT
                    KEYCODE_DPAD_UP,
                    KEYCODE_PAGE_UP,
                    KEYCODE_BUTTON_L1,
                    KEYCODE_BUTTON_B,
                    KEYCODE_MEDIA_PREVIOUS,
                    -> HardwareKeyAction.PREV
                    KEYCODE_ENTER,
                    KEYCODE_DPAD_CENTER,
                    KEYCODE_MENU,
                    -> HardwareKeyAction.TOGGLE_HUD
                    else -> HardwareKeyAction.NONE
                }
            }
        }
        return if (!invertDirection) raw else when (raw) {
            HardwareKeyAction.NEXT -> HardwareKeyAction.PREV
            HardwareKeyAction.PREV -> HardwareKeyAction.NEXT
            else -> raw
        }
    }
}
