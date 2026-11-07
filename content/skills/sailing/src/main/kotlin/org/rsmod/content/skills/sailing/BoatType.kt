package org.rsmod.content.skills.sailing

/**
 * The three player boat sizes. Everything about a hull's parts comes from its `dbtable.sailing_boat`
 * row ([row]); this enum only adds what the cache keeps elsewhere:
 *
 * - The deck template: every hull material has its own copy of the deck on the static map, laid
 *   out one template per 8 tiles along x starting at [TEMPLATE_BASE_X] (wood, oak, teak, mahogany,
 *   camphor, ironwood, rosewood: the hull option order), [zonesZ] zones tall from [templateBaseZ].
 *   The part rows give their loc positions relative to the wood template, so the same local
 *   offsets apply to every material.
 * - The world entity config the client draws the hull with (1 raft, 2 skiff, 3 sloop).
 *
 * Live stats observed on unmodified boats (fine units: 128 per tile), used when the part rows
 * leave a stat out: raft 192 base / 320 cap / 64 accel / 20 boost ticks / 20 hp; skiff 256 / 384 /
 * 64 / 24 / 125; sloop 256 / 448 / 128 / 30 / 200.
 */
enum class BoatType(
    val label: String,
    val rowName: String,
    val worldEntityType: Int,
    val zonesZ: Int,
    val templateBaseZ: Int,
    /** `1x3` / `2x5` / `3x8` in the sail animation names. */
    val sailSize: String,
    /** Helm loc animations (`_active01`, `_active01_loop`, `_trim_sails01`). */
    val helmSeqPrefix: String,
    /** Player animations at the helm (the human_ variants of the helm animations). */
    val playerHelmSeqPrefix: String,
    val defaults: Stats,
) {
    Raft(
        label = "raft",
        rowName = "dbrow.sailing_boat_raft",
        worldEntityType = 1,
        zonesZ = 1,
        templateBaseZ = 6456,
        sailSize = "1x3",
        helmSeqPrefix = "seq.sailing_alpha_helm_raft01",
        playerHelmSeqPrefix = "seq.human_sailing_alpha_helm_raft01",
        defaults = Stats(hpMax = 20, baseSpeed = 192, speedCap = 320, acceleration = 64, boostDuration = 20),
    ),
    Skiff(
        label = "skiff",
        rowName = "dbrow.sailing_boat_skiff",
        worldEntityType = 2,
        zonesZ = 1,
        templateBaseZ = 6448,
        sailSize = "2x5",
        helmSeqPrefix = "seq.sailing_alpha_helm_small01",
        playerHelmSeqPrefix = "seq.human_sailing_alpha_helm_small01",
        defaults = Stats(hpMax = 125, baseSpeed = 256, speedCap = 384, acceleration = 64, boostDuration = 24),
    ),
    Sloop(
        label = "sloop",
        rowName = "dbrow.sailing_boat_sloop",
        worldEntityType = 3,
        zonesZ = 2,
        templateBaseZ = 6432,
        sailSize = "3x8",
        helmSeqPrefix = "seq.sailing_helm_3x8",
        playerHelmSeqPrefix = "seq.human_sailing_helm_3x8",
        defaults = Stats(hpMax = 200, baseSpeed = 256, speedCap = 448, acceleration = 128, boostDuration = 30),
    );

    val row: BoatRow by lazy { BoatRow(RawRow.of(rowName).id) }

    /** The `sailing_boarded_boat_type` / `sailing_boat_N_type` value (0 raft, 1 skiff, 2 sloop). */
    val typeId: Int
        get() = ordinal

    /** West edge of the deck template for hull option [hull]. */
    fun templateX(hull: Int): Int = TEMPLATE_BASE_X + hull * TEMPLATE_STRIDE

    class Stats(
        val hpMax: Int,
        val baseSpeed: Int,
        val speedCap: Int,
        val acceleration: Int,
        val boostDuration: Int,
    )

    companion object {
        const val DECK_LEVEL = 1
        const val ZONES_X = 1
        const val TEMPLATE_BASE_X = 3840
        const val TEMPLATE_STRIDE = 8

        fun byLabel(label: String): BoatType? = entries.firstOrNull { it.label.equals(label, ignoreCase = true) }

        fun byTypeId(id: Int): BoatType? = entries.getOrNull(id)
    }
}
