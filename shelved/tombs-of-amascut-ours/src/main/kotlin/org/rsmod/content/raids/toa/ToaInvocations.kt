package org.rsmod.content.raids.toa

/**
 * Ported from RSPSApp/tsps (BSD-2-Clause), built from rsprox captures of live.
 *
 * Invocations: the party leader's difficulty toggles.
 * Each invocation has an index in the 3 31-bit words sent to interface 774/6729,
 * a raid level value, a category, and optional prerequisite dependencies.
 */
enum class ToaCategory(val isExclusive: Boolean) {
    Attempts(true),
    TimeLimit(true),
    HelpfulSpirit(true),
    PathLevel(true),
    Prayer(false),
    Restoration(false),
    Paths(false),
    Akkha(false),
    Kephri(false),
    Zebak(false),
    BaBa(false),
    TheWardens(false),
}

enum class ToaInvocation(
    val key: String,
    val index: Int,
    val category: ToaCategory,
    val level: Int,
    val requires: String? = null,
    val displayName: String = key,
) {
    TryAgain("TRY_AGAIN", 0, ToaCategory.Attempts, 5, displayName = "Try Again"),
    Persistence("PERSISTENCE", 1, ToaCategory.Attempts, 10, displayName = "Persistence"),
    SoftcoreRun("SOFTCORE_RUN", 2, ToaCategory.Attempts, 15, displayName = "Softcore Run"),
    HardcoreRun("HARDCORE_RUN", 3, ToaCategory.Attempts, 25, displayName = "Hardcore Run"),

    WalkForIt("WALK_FOR_IT", 4, ToaCategory.TimeLimit, 10, displayName = "Walk for It"),
    JogForIt("JOG_FOR_IT", 5, ToaCategory.TimeLimit, 15, displayName = "Jog for It"),
    RunForIt("RUN_FOR_IT", 6, ToaCategory.TimeLimit, 20, displayName = "Run for It"),
    SprintForIt("SPRINT_FOR_IT", 7, ToaCategory.TimeLimit, 25, displayName = "Sprint for It"),

    NeedSomeHelp("NEED_SOME_HELP", 8, ToaCategory.HelpfulSpirit, 15, displayName = "Need Some Help?"),
    NeedLessHelp("NEED_LESS_HELP", 9, ToaCategory.HelpfulSpirit, 25, displayName = "Need Less Help?"),
    NoHelpNeeded("NO_HELP_NEEDED", 10, ToaCategory.HelpfulSpirit, 40, displayName = "No Help Needed"),

    WalkThePath("WALK_THE_PATH", 11, ToaCategory.PathLevel, 50, displayName = "Walk the Path"),
    Pathseeker("PATHSEEKER", 12, ToaCategory.PathLevel, 15, displayName = "Pathseeker"),
    Pathfinder("PATHFINDER", 13, ToaCategory.PathLevel, 40, displayName = "Pathfinder"),
    Pathmaster("PATHMASTER", 14, ToaCategory.PathLevel, 50, displayName = "Pathmaster"),

    QuietPrayers("QUIET_PRAYERS", 15, ToaCategory.Prayer, 20, displayName = "Quiet Prayers"),
    DeadlyPrayers("DEADLY_PRAYERS", 16, ToaCategory.Prayer, 20, displayName = "Deadly Prayers"),

    OnADiet("ON_A_DIET", 17, ToaCategory.Restoration, 15, displayName = "On a Diet"),
    Dehydration("DEHYDRATION", 18, ToaCategory.Restoration, 30, displayName = "Dehydration"),
    OverlyDraining("OVERLY_DRAINING", 19, ToaCategory.Restoration, 15, displayName = "Overly Draining"),

    LivelyLarvae("LIVELY_LARVAE", 20, ToaCategory.Kephri, 5, displayName = "Lively Larvae"),
    MoreOverlords("MORE_OVERLORDS", 21, ToaCategory.Kephri, 15, displayName = "More Overlords"),
    BlowingMud("BLOWING_MUD", 22, ToaCategory.Kephri, 10, displayName = "Blowing Mud"),
    Medic("MEDIC", 23, ToaCategory.Kephri, 15, displayName = "Medic!"),
    AerialAssault("AERIAL_ASSAULT", 24, ToaCategory.Kephri, 10, displayName = "Aerial Assault"),

    NotJustAHead("NOT_JUST_A_HEAD", 25, ToaCategory.Zebak, 15, displayName = "Not Just a Head"),
    ArterialSpray("ARTERIAL_SPRAY", 26, ToaCategory.Zebak, 10, requires = "NOT_JUST_A_HEAD", displayName = "Arterial Spray"),
    BloodThinners("BLOOD_THINNERS", 27, ToaCategory.Zebak, 5, requires = "NOT_JUST_A_HEAD", displayName = "Blood Thinners"),
    UpsetStomach("UPSET_STOMACH", 28, ToaCategory.Zebak, 15, displayName = "Upset Stomach"),

    DoubleTrouble("DOUBLE_TROUBLE", 29, ToaCategory.Akkha, 20, displayName = "Double Trouble"),
    KeepBack("KEEP_BACK", 30, ToaCategory.Akkha, 10, displayName = "Keep Back"),
    StayVigilant("STAY_VIGILANT", 31, ToaCategory.Akkha, 15, displayName = "Stay Vigilant"),
    FeelingSpecial("FEELING_SPECIAL", 32, ToaCategory.Akkha, 20, displayName = "Feeling Special?"),

    MindTheGap("MIND_THE_GAP", 33, ToaCategory.BaBa, 10, displayName = "Mind the Gap!"),
    GottaHaveFaith("GOTTA_HAVE_FAITH", 34, ToaCategory.BaBa, 10, displayName = "Gotta Have Faith"),
    JungleJapes("JUNGLE_JAPES", 35, ToaCategory.BaBa, 5, displayName = "Jungle Japes"),
    ShakingThingsUp("SHAKING_THINGS_UP", 36, ToaCategory.BaBa, 10, displayName = "Shaking Things Up"),
    Boulderdash("BOULDERDASH", 37, ToaCategory.BaBa, 10, displayName = "Boulderdash"),

    AncientHaste("ANCIENT_HASTE", 38, ToaCategory.TheWardens, 10, displayName = "Ancient Haste"),
    Acceleration("ACCELERATION", 39, ToaCategory.TheWardens, 10, displayName = "Acceleration"),
    Penetration("PENETRATION", 40, ToaCategory.TheWardens, 10, displayName = "Penetration"),
    Overclocked("OVERCLOCKED", 41, ToaCategory.TheWardens, 10, displayName = "Overclocked"),
    Overclocked2("OVERCLOCKED_2", 42, ToaCategory.TheWardens, 10, requires = "OVERCLOCKED", displayName = "Overclocked 2"),
    Insanity("INSANITY", 43, ToaCategory.TheWardens, 50, requires = "OVERCLOCKED_2", displayName = "Insanity");

    companion object {
        const val BITS_PER_WORD = 31

        val BY_KEY = entries.associateBy { it.key }
        val BY_INDEX = entries.associateBy { it.index }
    }
}

class InvocationSettings(
    val bitmaps: IntArray = IntArray(3),
    var kcRequirement: Int = 0,
) {
    fun copy(): InvocationSettings = InvocationSettings(bitmaps.clone(), kcRequirement)

    fun isActive(key: String): Boolean {
        val inv = ToaInvocation.BY_KEY[key] ?: return false
        val word = if (inv.index > 61) 2 else if (inv.index > 30) 1 else 0
        val bit = 1 shl (inv.index % ToaInvocation.BITS_PER_WORD)
        return (bitmaps[word] and bit) != 0
    }

    fun isActive(inv: ToaInvocation): Boolean = isActive(inv.key)

    fun set(key: String, on: Boolean) {
        val inv = ToaInvocation.BY_KEY[key] ?: return
        val word = if (inv.index > 61) 2 else if (inv.index > 30) 1 else 0
        val bit = 1 shl (inv.index % ToaInvocation.BITS_PER_WORD)
        if (on) {
            bitmaps[word] = bitmaps[word] or bit
        } else {
            bitmaps[word] = bitmaps[word] and bit.inv()
        }
    }

    fun active(): List<ToaInvocation> = ToaInvocation.entries.filter { isActive(it.key) }

    val raidLevel: Int
        get() = active().sumOf { it.level }

    val modeName: String
        get() = when {
            raidLevel >= 300 -> "Expert"
            raidLevel >= 150 -> "Normal"
            else -> "Entry"
        }

    fun clear() {
        bitmaps.fill(0)
    }

    fun toggle(key: String): String? {
        val inv = ToaInvocation.BY_KEY[key] ?: return null
        if (isActive(key)) {
            toggleOff(key)
            return null
        }
        val req = inv.requires
        if (req != null && !isActive(req)) {
            val reqName = ToaInvocation.BY_KEY[req]?.displayName ?: req
            return "You cannot activate this invocation without first enabling <col=ff0000>$reqName</col>."
        }
        if (inv.category.isExclusive) {
            for (other in ToaInvocation.entries) {
                if (other.category == inv.category) set(other.key, false)
            }
        }
        set(key, true)
        return null
    }

    private fun toggleOff(key: String) {
        for (other in ToaInvocation.entries) {
            if (other.requires == key && isActive(other.key)) {
                toggleOff(other.key)
            }
        }
        set(key, false)
    }

    fun permittedTeamDeaths(): Int =
        when {
            isActive(ToaInvocation.HardcoreRun) -> 1
            isActive(ToaInvocation.SoftcoreRun) -> 3
            isActive(ToaInvocation.Persistence) -> 5
            isActive(ToaInvocation.TryAgain) -> 10
            else -> -1
        }

    fun timeLimitMinutes(): Int =
        when {
            isActive(ToaInvocation.SprintForIt) -> 25
            isActive(ToaInvocation.RunForIt) -> 30
            isActive(ToaInvocation.JogForIt) -> 35
            isActive(ToaInvocation.WalkForIt) -> 40
            else -> -1
        }

    fun supplyFactor(): Double =
        when {
            isActive(ToaInvocation.NoHelpNeeded) -> 0.1
            isActive(ToaInvocation.NeedLessHelp) -> 0.33
            isActive(ToaInvocation.NeedSomeHelp) -> 0.66
            else -> 1.0
        }

    fun startingPathLevel(): Int =
        when {
            isActive(ToaInvocation.Pathmaster) -> 3
            isActive(ToaInvocation.Pathfinder) -> 2
            isActive(ToaInvocation.Pathseeker) -> 1
            else -> 0
        }
}
