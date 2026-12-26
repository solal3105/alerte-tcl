package com.alertetcl.shared.models

import com.alertetcl.shared.geo.LinePath

/** Une ligne du réseau et ses tracés : un par sens et par variante, parfois en plusieurs morceaux. */
class NetworkLine(val name: String, val isTram: Boolean, val paths: List<LinePath>)
