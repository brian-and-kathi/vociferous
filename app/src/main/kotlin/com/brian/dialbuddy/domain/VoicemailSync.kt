package com.brian.dialbuddy.domain

const val FI_VOICEMAIL_PACKAGE = "com.google.android.apps.tycho"

const val FI_VOICEMAIL_CHANGE_RECEIVER =
    "com.google.android.apps.tycho.voicemail.VoicemailChangeReceiver"

const val FI_VOICEMAIL_DOWNLOAD_RECEIVER =
    "com.google.android.apps.tycho.voicemail.VoicemailDownloadReceiver"

data class VoicemailFetchTarget(
    val packageName: String,
    val receiverClass: String?,
)

data class DirtyDelete(
    val id: Long,
    val sourcePackage: String?,
)

data class CarrierSyncTarget(
    val packageName: String,
    val receiverClass: String,
)

fun carrierSyncTarget(sourcePackage: String?): CarrierSyncTarget? {
    val pkg = sourcePackage?.takeIf { it.isNotBlank() } ?: FI_VOICEMAIL_PACKAGE
    if (pkg != FI_VOICEMAIL_PACKAGE) return null
    return CarrierSyncTarget(pkg, FI_VOICEMAIL_CHANGE_RECEIVER)
}

fun voicemailFetchTarget(sourcePackage: String?): VoicemailFetchTarget {
    val pkg = sourcePackage?.takeIf { it.isNotBlank() } ?: FI_VOICEMAIL_PACKAGE
    val receiver = if (pkg == FI_VOICEMAIL_PACKAGE) FI_VOICEMAIL_DOWNLOAD_RECEIVER else null
    return VoicemailFetchTarget(pkg, receiver)
}

fun deletesToUpload(rows: List<DirtyDelete>): List<DirtyDelete> =
    rows.filter { carrierSyncTarget(it.sourcePackage) != null }
