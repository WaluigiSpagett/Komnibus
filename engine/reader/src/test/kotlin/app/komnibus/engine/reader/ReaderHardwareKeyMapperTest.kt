package app.komnibus.engine.reader

import org.junit.Assert.assertEquals
import org.junit.Test

class ReaderHardwareKeyMapperTest {

    @Test
    fun `maps volume keys only when volume navigation is enabled`() {
        assertEquals(
            HardwareKeyAction.NONE,
            ReaderHardwareKeyMapper.mapKeyCode(
                ReaderHardwareKeyMapper.KEYCODE_VOLUME_DOWN,
                isRtl = false,
                volumeKeyNavEnabled = false,
                hardwareKeyNavEnabled = true,
            ),
        )
        assertEquals(
            HardwareKeyAction.NEXT,
            ReaderHardwareKeyMapper.mapKeyCode(
                ReaderHardwareKeyMapper.KEYCODE_VOLUME_DOWN,
                isRtl = false,
                volumeKeyNavEnabled = true,
                hardwareKeyNavEnabled = false,
            ),
        )
        assertEquals(
            HardwareKeyAction.PREV,
            ReaderHardwareKeyMapper.mapKeyCode(
                ReaderHardwareKeyMapper.KEYCODE_VOLUME_UP,
                isRtl = false,
                volumeKeyNavEnabled = true,
                hardwareKeyNavEnabled = false,
            ),
        )
    }

    @Test
    fun `flips left right keys in RTL and supports direction inversion`() {
        assertEquals(
            HardwareKeyAction.NEXT,
            ReaderHardwareKeyMapper.mapKeyCode(
                ReaderHardwareKeyMapper.KEYCODE_DPAD_RIGHT,
                isRtl = false,
                volumeKeyNavEnabled = false,
                hardwareKeyNavEnabled = true,
            ),
        )
        assertEquals(
            HardwareKeyAction.PREV,
            ReaderHardwareKeyMapper.mapKeyCode(
                ReaderHardwareKeyMapper.KEYCODE_DPAD_RIGHT,
                isRtl = true,
                volumeKeyNavEnabled = false,
                hardwareKeyNavEnabled = true,
            ),
        )
        assertEquals(
            HardwareKeyAction.NEXT,
            ReaderHardwareKeyMapper.mapKeyCode(
                ReaderHardwareKeyMapper.KEYCODE_PAGE_UP,
                isRtl = false,
                volumeKeyNavEnabled = false,
                hardwareKeyNavEnabled = true,
                invertDirection = true,
            ),
        )
        assertEquals(
            HardwareKeyAction.TOGGLE_HUD,
            ReaderHardwareKeyMapper.mapKeyCode(
                ReaderHardwareKeyMapper.KEYCODE_ENTER,
                isRtl = false,
                volumeKeyNavEnabled = false,
                hardwareKeyNavEnabled = true,
            ),
        )
    }
}
