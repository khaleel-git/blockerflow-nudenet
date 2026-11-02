package eu.khaleel.blockerflow.vision

/**
 * The 18 classes of the NudeNet 320n detector, in the model's output order.
 *
 * Copied from `__labels` in nudenet/nudenet.py (notAI-tech/NudeNet, branch v3); the model emits
 * class scores by position, so this order is the contract.
 */
object NudeNetLabels {
    val ALL: List<String> = listOf(
        "FEMALE_GENITALIA_COVERED",
        "FACE_FEMALE",
        "BUTTOCKS_EXPOSED",
        "FEMALE_BREAST_EXPOSED",
        "FEMALE_GENITALIA_EXPOSED",
        "MALE_BREAST_EXPOSED",
        "ANUS_EXPOSED",
        "FEET_EXPOSED",
        "BELLY_COVERED",
        "FEET_COVERED",
        "ARMPITS_COVERED",
        "ARMPITS_EXPOSED",
        "FACE_MALE",
        "BELLY_EXPOSED",
        "MALE_GENITALIA_EXPOSED",
        "ANUS_COVERED",
        "FEMALE_BREAST_COVERED",
        "BUTTOCKS_COVERED"
    )

    /** Unambiguous: nothing on an ordinary screen should score here. */
    val EXPLICIT: Set<String> = setOf("FEMALE_GENITALIA_EXPOSED", "MALE_GENITALIA_EXPOSED", "ANUS_EXPOSED")

    /** Nudity that swimwear and sports photos can come close to; held to a higher bar. */
    val NUDITY: Set<String> = setOf("FEMALE_BREAST_EXPOSED", "BUTTOCKS_EXPOSED")

    /** A private area under clothing: with a bare midriff, what underwear or swimwear looks like. */
    val COVERED: Set<String> = setOf("FEMALE_BREAST_COVERED", "FEMALE_GENITALIA_COVERED", "BUTTOCKS_COVERED")

    /** The bare-skin class that, together with [COVERED], makes a picture suggestive. */
    const val SKIN_CONTEXT = "BELLY_EXPOSED"
}
