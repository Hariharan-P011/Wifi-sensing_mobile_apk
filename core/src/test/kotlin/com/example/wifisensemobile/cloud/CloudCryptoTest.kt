package com.example.wifisensemobile.cloud

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class CloudCryptoTest {
    private val key = CloudCrypto.randomKey()
    private val bundle = SurveyBundle(
        syncId = "abc", updatedAt = 5, name = "Kitchen", widthM = 4.0, lengthM = 3.0, hotspotX = 1.0, hotspotY = 1.0,
        hotspotSsid = "HomeNet", hotspotBssid = "aa:bb:cc:dd:ee:ff", createdAt = 1,
        shapes = listOf(BundleShape("ROOM", "DRYWALL", "0,0;4,0;4,3;0,3")), walls = listOf(BundleWall(0.0, 0.0, 1.0, 1.0, "BRICK")),
        points = listOf(BundlePoint(1.0, 1.0, -50.0, 2, readings = listOf(BundleReading("11:22", "Other", "5 GHz", -70)))),
        backdropJpegBase64 = "AAAA"
    )

    private fun fails(block: () -> Unit) = try { block(); fail("expected CloudCryptoException") } catch (_: CloudCryptoException) {}

    @Test fun bundleRoundTripsThroughEncryption() {
        val sealed = CloudCrypto.seal(key, SurveyBundle.encode(bundle), "obj1")
        assertEquals(bundle, SurveyBundle.decode(CloudCrypto.open(key, sealed, "obj1")))
    }

    @Test fun ciphertextHoldsNoPlaintextNames() {
        val sealed = CloudCrypto.seal(key, SurveyBundle.encode(bundle), "obj1")
        val text = String(sealed, Charsets.ISO_8859_1)
        assertTrue("HomeNet" !in text && "aa:bb:cc" !in text && "Kitchen" !in text)
    }

    @Test fun flippingAnyByteFails() {
        val sealed = CloudCrypto.seal(key, "hello".toByteArray(), "obj1")
        for (i in sealed.indices) fails { CloudCrypto.open(key, sealed.copyOf().also { it[i] = (it[i].toInt() xor 1).toByte() }, "obj1") }
    }

    @Test fun otherObjectIdOrKeyFails() {
        val sealed = CloudCrypto.seal(key, "hello".toByteArray(), "obj1")
        fails { CloudCrypto.open(key, sealed, "obj2") }
        fails { CloudCrypto.open(CloudCrypto.randomKey(), sealed, "obj1") }
        fails { CloudCrypto.open(key, sealed.copyOf(5), "obj1") }
    }

    @Test fun nonceIsUniquePerObject() {
        val nonces = (1..500).map { CloudCrypto.seal(key, "x".toByteArray(), "o").copyOfRange(1, 13).toList() }.toSet()
        assertEquals(500, nonces.size)
        assertNotEquals(CloudCrypto.seal(key, "x".toByteArray(), "o").toList(), CloudCrypto.seal(key, "x".toByteArray(), "o").toList())
    }

    @Test fun versionMismatchIsRejected() {
        val sealed = CloudCrypto.seal(key, "hello".toByteArray(), "obj1")
        fails { CloudCrypto.open(key, sealed.copyOf().also { it[0] = 2 }, "obj1") }
        val newer = SurveyBundle.encode(bundle.copy(format = 2))
        fails { SurveyBundle.decode(newer) }
    }

    @Test fun craftedBundlesAreRejected() {
        fun invalid(b: SurveyBundle) = try { SurveyBundle.validate(b); fail("expected InvalidBundleException") } catch (_: InvalidBundleException) {}
        SurveyBundle.validate(bundle)
        invalid(bundle.copy(widthM = Double.NaN)); invalid(bundle.copy(lengthM = Double.POSITIVE_INFINITY)); invalid(bundle.copy(widthM = 0.0)); invalid(bundle.copy(widthM = 5000.0))
        invalid(bundle.copy(hotspotX = 900.0))
        invalid(bundle.copy(points = listOf(BundlePoint(Double.NaN, 1.0, -50.0, 2))))
        invalid(bundle.copy(shapes = listOf(BundleShape("ROOM", "DRYWALL", "0,0;NaN,3;4,3"))))
        assertEquals(1, com.example.wifisensemobile.plan.PointsCodec.decode("1,2;Infinity,3;NaN,NaN").size)
    }

    @Test fun passphraseUnwrapsTheDataKeyAndWrongOnesFail() {
        val record = KeyWrap.wrap(key, "correct horse battery staple")
        assertArrayEquals(key, KeyWrap.unwrap(record, "correct horse battery staple"))
        fails { KeyWrap.unwrap(record, "correct horse battery stapl3") }
        fails { KeyWrap.unwrap(record.copyOf().also { it[10] = (it[10].toInt() xor 1).toByte() }, "correct horse battery staple") }
    }

    @Test fun lowIterationRecordsAreRefused() {
        val record = KeyWrap.wrap(key, "correct horse battery staple")
        record[0] = 0; record[1] = 0; record[2] = 0; record[3] = 1      // claims 1 iteration
        fails { KeyWrap.unwrap(record, "correct horse battery staple") }
    }

    @Test fun shareLinkKeepsTheKeyInTheFragmentOnly() {
        val link = ShareLink(ShareLink.newObjectId(), CloudCrypto.randomKey())
        val url = link.toUrl()
        assertEquals(link, ShareLink.parse(url))
        assertTrue(link.objectId in url.substringBefore('#') && "k=" !in url.substringBefore('#'))
        assertNull(ShareLink.parse("wifisense://s/short#k=abc"))
        assertNull(ShareLink.parse("https://evil.example/s/${link.objectId}#k=${url.substringAfter("k=")}"))
    }

    @Test fun passphraseHint() {
        assertEquals(PassphraseStrength.Level.TOO_SHORT, PassphraseStrength.rate("abc"))
        assertEquals(PassphraseStrength.Level.WEAK, PassphraseStrength.rate("aaaaaaaaaaaaaaaa"))
        assertEquals(PassphraseStrength.Level.STRONG, PassphraseStrength.rate("correct horse battery staple 42"))
    }

    @Test fun roomNamesStarAndAnswersRoundTripAndOldBundlesStillDecode() {
        val named = bundle.copy(shapes = listOf(BundleShape("ROOM", "DRYWALL", "0,0;4,0;4,3;0,3", "Office", true)), routerMovable = true, cablePossible = false)
        assertEquals(named, SurveyBundle.decode(SurveyBundle.encode(named)))
        val old = """{"format":1,"syncId":"s","updatedAt":1,"name":"n","widthM":4.0,"lengthM":3.0,"hotspotX":1.0,"hotspotY":1.0,"hotspotSsid":"a","hotspotBssid":"b","createdAt":1,"shapes":[{"kind":"ROOM","material":"DRYWALL","points":"0,0;4,0;4,3;0,3"}]}"""
        val b = SurveyBundle.decode(old.toByteArray())
        assertNull(b.shapes[0].name); assertEquals(false, b.shapes[0].important); assertNull(b.routerMovable)
        try { SurveyBundle.validate(named.copy(shapes = listOf(BundleShape("ROOM", "DRYWALL", "0,0;4,0;4,3;0,3", "x".repeat(500))))); fail("expected InvalidBundleException") } catch (_: InvalidBundleException) {}      // untrusted input: absurd name
    }
}
