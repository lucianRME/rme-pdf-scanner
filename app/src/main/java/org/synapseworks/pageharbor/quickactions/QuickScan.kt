package org.synapseworks.pageharbor.quickactions

/** Stable wire names are also the IDs of shortcuts dragged to the launcher. */
internal enum class QuickScan(val id: String) {
    DOCUMENT("scan_document"),
    RECEIPT("scan_receipt"),
    CARD("scan_id_card");

    fun action(applicationId: String) = "$applicationId.quick.$id"

    companion object {
        fun parse(applicationId: String, action: String?): QuickScan? =
            entries.firstOrNull { it.action(applicationId) == action }
    }
}
