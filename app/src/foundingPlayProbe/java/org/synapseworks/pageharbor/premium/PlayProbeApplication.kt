package org.synapseworks.pageharbor.premium

internal class PlayProbeApplication : PilotApplication(), ReadOnlyPurchaseCheck, CatalogPanel {
    override suspend fun checkStore(): String {
        check(packageName.endsWith(".phase2test"))
        return PlayStoreReader(this).checkOwnershipConnection()
    }
}
