package io.github.warikoda.vouchercheck.provider

data class RelativeRect(val left: Float, val top: Float, val right: Float, val bottom: Float)

enum class ScanLayoutSpec(val barcodeRegion: RelativeRect, val pinRegion: RelativeRect?) {
    ABOVE_BARCODE_RIGHT(RelativeRect(.04f, .28f, .96f, .72f), RelativeRect(.60f, .04f, .96f, .30f)),
    BELOW_BARCODE(RelativeRect(.04f, .20f, .96f, .62f), RelativeRect(.04f, .66f, .60f, .94f)),
    FREE_CROP(RelativeRect(.04f, .25f, .96f, .75f), RelativeRect(.30f, .35f, .70f, .65f)),
    NONE(RelativeRect(.04f, .25f, .96f, .75f), null),
}
