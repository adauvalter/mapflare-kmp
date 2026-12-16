package com.dauvalter.mapflare.sample

/** Public servers want to know who asks, and some refuse the default names of the platforms. */
internal const val USER_AGENT = "mapflare-sample"

/** The body of a successful answer. Throws for anything else. */
internal expect suspend fun httpGet(url: String): String
