package com.somoscuidadores.pv.notifications.infrastructure.push;

import static org.assertj.core.api.Assertions.assertThat;

import com.somoscuidadores.pv.support.WebPushTestKeys;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.Signature;
import java.time.Instant;
import java.util.Base64;
import org.junit.jupiter.api.Test;

class WebPushCryptoTest {

    private static final Base64.Decoder D = Base64.getUrlDecoder();
    private static final Base64.Encoder E = Base64.getUrlEncoder().withoutPadding();

    /** Ejemplo del RFC 8291, apéndice A: con la misma clave efímera y sal, el resultado debe ser idéntico. */
    @Test
    void encryptsExactlyLikeTheRfcExample() throws Exception {
        byte[] asPublic = D.decode("BP4z9KsN6nGRTbVYI_c7VJSPQTBtkgcy27mlmlMoZIIgDll6e3vCYLocInmYWAmS6TlzAC8wEqKK6PBru3jl7A8");
        var asPrivate = WebPushCrypto.privateKey(D.decode("yfWPiYE-n46HLnH0KqZOF1fJJU3MYrct3AELtAQ-oRw"));
        KeyPair as = new KeyPair(WebPushCrypto.publicKey(asPublic), asPrivate);
        byte[] uaPublic = D.decode("BCVxsr7N_eNgVRqvHtD0zTZsEc6-VV-JvLexhqUzORcxaOzi6-AYWXvTBHm4bjyPjs7Vd8pZGH6SRpkNtoIAiw4");
        byte[] auth = D.decode("BTBZMqHH6r4Tts7J_aSIgg");
        byte[] salt = D.decode("DGv6ra1nlYgDCS1FRnbzlw");

        byte[] body = WebPushCrypto.encrypt("When I grow up, I want to be a watermelon".getBytes(StandardCharsets.UTF_8),
            uaPublic, auth, as, salt);

        assertThat(E.encodeToString(body)).isEqualTo("DGv6ra1nlYgDCS1FRnbzlwAAEABBBP4z9KsN6nGRTbVYI_c7VJSPQTBtkgcy27mlmlMo"
            + "ZIIgDll6e3vCYLocInmYWAmS6TlzAC8wEqKK6PBru3jl7A_yl95bQpu6cVPTpK4Mqgkf1CXztLVBSt2Ks3oZwbuwXPXLWyouBWLVWGNWQexSg"
            + "Sxsj_Qulcy4a-fN");
        assertThat(WebPushCrypto.matches(asPrivate, WebPushCrypto.publicKey(asPublic))).isTrue();
    }

    @Test
    void aRandomEncryptionIsReadableOnlyByTheBrowser() throws Exception {
        WebPushTestKeys browser = WebPushTestKeys.generate();
        byte[] payload = "{\"title\":\"Servicio disponible\"}".getBytes(StandardCharsets.UTF_8);

        byte[] body = WebPushCrypto.encrypt(payload, browser.publicKey(), browser.auth());

        assertThat(browser.decrypt(body)).isEqualTo(payload);
        assertThat(WebPushCrypto.encrypt(payload, browser.publicKey(), browser.auth())).isNotEqualTo(body); // sal nueva
    }

    @Test
    void vapidHeaderIsAValidEs256TokenForThePushService() throws Exception {
        WebPushTestKeys vapid = WebPushTestKeys.generate();
        String header = WebPushCrypto.vapidAuthorization(WebPushCrypto.privateKey(vapid.privateScalar()),
            E.encodeToString(vapid.publicKey()), "https://fcm.googleapis.com", "mailto:avisos@pv.test",
            Instant.ofEpochSecond(2_000_000_000L));

        assertThat(header).startsWith("vapid t=").endsWith(", k=" + E.encodeToString(vapid.publicKey()));
        String jwt = header.substring("vapid t=".length(), header.indexOf(", k="));
        String[] parts = jwt.split("\\.");
        assertThat(new String(D.decode(parts[1]), StandardCharsets.UTF_8))
            .isEqualTo("{\"aud\":\"https://fcm.googleapis.com\",\"exp\":2000000000,\"sub\":\"mailto:avisos@pv.test\"}");
        Signature v = Signature.getInstance("SHA256withECDSAinP1363Format");
        v.initVerify(WebPushCrypto.publicKey(vapid.publicKey()));
        v.update((parts[0] + "." + parts[1]).getBytes(StandardCharsets.US_ASCII));
        assertThat(v.verify(D.decode(parts[2]))).isTrue();
    }

    @Test
    void onlyKnownPushServicesAreAccepted() {
        WebPushTestKeys vapid = WebPushTestKeys.generate();
        var sender = new WebPushSender(E.encodeToString(vapid.publicKey()), E.encodeToString(vapid.privateScalar()),
            "mailto:a@pv.test", java.util.List.of("fcm.googleapis.com", "*.notify.windows.com"), java.time.Clock.systemUTC());

        assertThat(sender.enabled()).isTrue();
        assertThat(sender.accepts("https://fcm.googleapis.com/fcm/send/abc")).isTrue();
        assertThat(sender.accepts("https://wns2-par02p.notify.windows.com/w/?token=x")).isTrue();
        assertThat(sender.accepts("http://fcm.googleapis.com/fcm/send/abc")).as("sin https").isFalse();
        assertThat(sender.accepts("https://evil.example/fcm.googleapis.com")).isFalse();
        assertThat(sender.accepts("https://fcm.googleapis.com.evil.example/x")).isFalse();
        assertThat(sender.accepts("https://user@fcm.googleapis.com/x")).isFalse();
        assertThat(sender.accepts("http://169.254.169.254/latest")).isFalse();
        assertThat(sender.accepts("no es una url")).isFalse();
    }

    @Test
    void withoutKeysPushIsDisabled() {
        var sender = new WebPushSender("", "", "mailto:a@pv.test", java.util.List.of(), java.time.Clock.systemUTC());
        assertThat(sender.enabled()).isFalse();
        assertThat(sender.publicKey()).isNull();
    }
}
