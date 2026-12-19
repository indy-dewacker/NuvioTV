package com.nuvio.tv.data.local

import com.nuvio.tv.domain.model.catalogRowLegacyKey
import com.nuvio.tv.domain.model.catalogTypeKey

/** The key a home catalog row's order, visibility and custom title are stored under. */
internal fun homeCatalogKey(addonId: String, type: String, catalogId: String): String {
    return catalogRowLegacyKey(addonId, type, catalogId)
}

/** The older disabled-catalog key, built from the addon URL; still honoured when reading. */
internal fun homeLegacyDisabledCatalogKey(
    addonBaseUrl: String,
    type: String,
    catalogId: String,
    catalogName: String
): String {
    return "${addonBaseUrl}_${catalogTypeKey(type)}_${catalogId}_${catalogName}"
}
