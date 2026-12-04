package com.brian.dialbuddy.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class VoicemailSyncTest {
    @Test
    fun fiDeletesWakeTheFiChangeReceiver() {
        val target = carrierSyncTarget(FI_VOICEMAIL_PACKAGE)
        assertEquals(FI_VOICEMAIL_PACKAGE, target?.packageName)
        assertEquals(FI_VOICEMAIL_CHANGE_RECEIVER, target?.receiverClass)
        assertEquals(FI_VOICEMAIL_PACKAGE, carrierSyncTarget(null)?.packageName)
        assertEquals(FI_VOICEMAIL_PACKAGE, carrierSyncTarget("  ")?.packageName)
    }

    @Test
    fun fiAudioGoesToTheDownloadReceiver() {
        val target = voicemailFetchTarget(FI_VOICEMAIL_PACKAGE)
        assertEquals(FI_VOICEMAIL_PACKAGE, target.packageName)
        assertEquals(FI_VOICEMAIL_DOWNLOAD_RECEIVER, target.receiverClass)
        assertEquals(FI_VOICEMAIL_DOWNLOAD_RECEIVER, voicemailFetchTarget(null).receiverClass)
        assertEquals(FI_VOICEMAIL_DOWNLOAD_RECEIVER, voicemailFetchTarget("  ").receiverClass)
    }

    @Test
    fun otherCarriersFetchByPackage() {
        val target = voicemailFetchTarget("com.example.voicemail")
        assertEquals("com.example.voicemail", target.packageName)
        assertNull(target.receiverClass)
    }

    @Test
    fun otherCarriersAreLeftAlone() {
        assertNull(carrierSyncTarget("com.example.voicemail"))
    }

    @Test
    fun uploadKeepsOnlyRowsTheCarrierCanSee() {
        val fi = DirtyDelete(1, FI_VOICEMAIL_PACKAGE)
        val blank = DirtyDelete(2, null)
        val other = DirtyDelete(3, "com.example.voicemail")
        assertEquals(listOf(fi, blank), deletesToUpload(listOf(fi, other, blank)))
    }
}
