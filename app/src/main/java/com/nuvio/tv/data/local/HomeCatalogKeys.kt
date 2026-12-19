package com.nuvio.tv.data.local

import com.nuvio.tv.domain.model.catalogTypeKey

/** The older disabled-catalog key, built from the addon URL; still honoured when reading. */
internal fun homeLegacyDisabledCatalogKey(
    addonBaseUrl: String,
    type: String,
    catalogId: String,
    catalogName: String
): String {
    return "${addonBaseUrl}_${catalogTypeKey(type)}_${catalogId}_${catalogName}"
}
