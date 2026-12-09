package sg.purpleline.scout;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;

public class RelayClientTest {
    @Test
    public void onlyDebugCanUseTheUsbLoopbackUrl() {
        assertEquals("http://127.0.0.1:8787", RelayClient.baseUrl("http://127.0.0.1:8787/", true));
        assertEquals("", RelayClient.baseUrl("http://127.0.0.1:8787", false));
        assertEquals("", RelayClient.baseUrl("http://scout.example", true));
        assertEquals("", RelayClient.baseUrl("https://scout.example@other.example", false));
        assertEquals("", RelayClient.baseUrl("https://scout.example/?token=anything", false));
        assertEquals("https://scout.example", RelayClient.baseUrl("https://scout.example/", false));
    }

    @Test
    public void scrollingRequestSendsOnlyTheOrderedImages() throws Exception {
        JSONObject body = RelayClient.requestBody(List.of(new byte[]{1}, new byte[]{2}, new byte[]{3}));
        JSONArray images = body.getJSONArray("images");
        assertEquals(1, body.length());
        assertEquals(3, images.length());
        assertEquals("AQ==", images.getString(0));
        assertEquals("Ag==", images.getString(1));
        assertEquals("Aw==", images.getString(2));
    }

    @Test
    public void quotaAndServiceFailuresAreDifferent() {
        assertEquals(RelayClient.Failure.QUOTA, RelayClient.failureFor(429, "{\"error\":\"quota\"}"));
        assertEquals(RelayClient.Failure.BUSY, RelayClient.failureFor(429, "{\"error\":\"throttled\"}"));
        assertEquals(RelayClient.Failure.UNAVAILABLE, RelayClient.failureFor(503, ""));
        assertEquals(RelayClient.Failure.TIMEOUT, RelayClient.failureFor(504, ""));
    }

    @Test
    public void unconfiguredBuildUsesItsBasicCheck() {
        RelayClient client = new RelayClient("", false);
        RelayClient.CheckException error = assertThrows(RelayClient.CheckException.class,
                () -> client.check(List.of(new byte[]{1})));
        assertEquals(RelayClient.Failure.NOT_CONFIGURED, error.failure);
    }
}
