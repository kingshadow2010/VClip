package dev.vclip.capture;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class DeviceFailureTest {
    @Test void deviceDiagnosticsSurviveFormatting() {
        assertFalse(WindowCapture.deviceUnavailable(null));
        assertTrue(WindowCapture.deviceUnavailable("Failed to create D3D11VA device"));
        assertTrue(WindowCapture.deviceUnavailable("[gfxcapture] dxgi_error_device_removed"));
        assertTrue(WindowCapture.deviceUnavailable("DXGI_ERROR_DEVICE_RESET"));
        assertTrue(WindowCapture.deviceUnavailable("DXGI_ERROR_DEVICE_HUNG"));
        assertTrue(WindowCapture.deviceUnavailable("HRESULT=0x887A0005"));
        assertTrue(WindowCapture.deviceUnavailable("(0x887a0006)"));
        assertTrue(WindowCapture.deviceUnavailable("0X887A0007"));
        assertFalse(WindowCapture.deviceUnavailable("DXGI_ERROR_DEVICE_HUNG_UP"));
        assertFalse(WindowCapture.deviceUnavailable("0x887a00050"));
        assertFalse(WindowCapture.deviceUnavailable("0x887A0001"));
        assertFalse(WindowCapture.deviceUnavailable("No such filter: 'gfxcapture'"));
        assertFalse(WindowCapture.deviceUnavailable("Desktop idle"));
        assertFalse(WindowCapture.deviceUnavailable(""));
        for (boolean desktop : new boolean[]{false, true}) {
            var failure = WindowCapture.diagnostic(desktop, "EOF", "HRESULT=0x887A0005");
            assertTrue(WindowCapture.deviceUnavailable(failure));
            assertTrue(failure.startsWith(desktop ? "Desktop capture:" : "Window capture:"));
            assertTrue(failure.contains("HRESULT=0x887A0005"));
        }
    }
}
