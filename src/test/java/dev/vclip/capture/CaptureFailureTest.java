package dev.vclip.capture;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class CaptureFailureTest {
    @Test void deviceFailureKeepsSourceAndNativeReason() {
        String nativeError = "[Parsed_gfxcapture_0] Failed to create D3D11VA device.";
        for (boolean desktop : new boolean[]{false,true}) {
            String message = WindowCapture.diagnostic(desktop,"Pipe closed",nativeError);
            assertTrue(message.startsWith(desktop ? "Desktop capture: D3D11" : "Window capture: D3D11"));
            assertTrue(message.contains(nativeError));
            assertTrue(WindowCapture.deviceUnavailable(message));
        }
    }

    @Test void transientFailureAndMissingFilterAreNotDeviceLoss() {
        assertFalse(WindowCapture.deviceUnavailable(null));
        assertFalse(WindowCapture.deviceUnavailable(WindowCapture.diagnostic(false,"EOF","")));
        String message = WindowCapture.diagnostic(true,"EOF","No such filter: 'gfxcapture'");
        assertTrue(message.contains("Install FFmpeg"));
        assertFalse(WindowCapture.deviceUnavailable(message));
    }
}
