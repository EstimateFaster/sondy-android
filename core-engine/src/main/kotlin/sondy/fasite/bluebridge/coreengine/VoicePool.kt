package sondy.fasite.bluebridge.coreengine

/**
 * Story Forge 63-category Fish Audio voice pool inherited verbatim from
 * Story Forge commit `f1d262b9` (MIT License) via Sondy Engine Lab `voices_pool.py`.
 *
 * Attribution: Story Forge (MIT License).
 * Invariants:
 * - Exactly 63 categories (`narrator_male` + 62 character categories).
 * - Default narrator is fixed to `narrator_male` (`59cb5986671546eaa6ca8ae6f29f6d22`).
 * - User manual voice overrides always take precedence over automatic assignment.
 */
data class VoiceCategorySpec(
    val category: String,
    val voiceId: String,
    val label: String,
    val gender: String,
    val tier: String,
    val speed: Float? = null,
)

object VoicePool {
    const val NARRATOR_CATEGORY: String = "narrator_male"
    const val NARRATOR_VOICE_ID: String = "59cb5986671546eaa6ca8ae6f29f6d22"

    val ALL: List<VoiceCategorySpec> = listOf(
        VoiceCategorySpec("narrator_male", "59cb5986671546eaa6ca8ae6f29f6d22", "【旁白】沉稳大气播音腔(固定旁白,不分配给角色)", "male", "narrator", null),
        VoiceCategorySpec("male_lead_serious", "9b1d37d9e5074ee7b49840495e2fb2e3", "【男主】沉稳磁性·深思熟虑/内敛威严(亦可男配)", "male", "protagonist", null),
        VoiceCategorySpec("male_lead_warm", "ecca6a81948244d4ad1f727aebbded7f", "【男主·备选】清朗朴实·坚韧(亦可男配)", "male", "protagonist", null),
        VoiceCategorySpec("male_weak", "e1492975c9364d24aab5fe63a38d3022", "【男主·文弱型】低声细语·柔弱敏感(亦可男配,不适合强硬角色)", "male", "protagonist", null),
        VoiceCategorySpec("male_youth_18", "8ae19c06b5bc48968c4bf57bdeed5495", "【男主·少年】18岁左右·轻柔清朗(亦可男配)", "male", "protagonist", null),
        VoiceCategorySpec("male_gentle_young", "8adf850e94b548bc82f399524670d8c2", "【男主/男配】青年·细腻柔和舒缓·内心戏/温柔角色", "male", "protagonist", null),
        VoiceCategorySpec("male_brother", "3f62b49f697a4c0da3ee5cfd91d896b4", "【男配】浑厚郑重·兄长/挚友型", "male", "supporting", 1.15f),
        VoiceCategorySpec("male_young_master", "15896f78e288417db16cc34da8fc6f09", "【男配】世家子弟/少侠·语气带讥诮", "male", "supporting", null),
        VoiceCategorySpec("male_young_support", "949883a2776a4dfb9fd265080f50b93d", "【男配/龙套】青年·迟疑犹豫·跟班/没主见型", "male", "supporting", null),
        VoiceCategorySpec("male_middle", "b479a3fd424b4989b55a9a763b54da2b", "【男配·长辈】中年男性·厚重权威(父亲/长辈/上位者)", "male", "supporting", null),
        VoiceCategorySpec("male_middle_accent", "a602ca0c05174d4aaed8182a0f0dc8ff", "【男配·市井】中年男性·市井口音(算命先生/神秘老者/爷叔)", "male", "supporting", null),
        VoiceCategorySpec("male_feminine", "881e3929b9914ae1ad72781fdb3d3121", "【男配】阴柔俊美男子·男娘型·可爱", "male", "supporting", null),
        VoiceCategorySpec("male_brother_17", "24aa8a3fca444287bd19ac4a70a10206", "【龙套】少年路人·音色偏尖·惊讶咋舌感(17岁左右)", "male", "minor", null),
        VoiceCategorySpec("male_youth", "acd7c7cafa334bd0874df6118d036848", "【龙套·少年】稚嫩·12~16岁", "male", "minor", null),
        VoiceCategorySpec("male_villain", "1daf1285298d4535b5a92c71e0a60a4a", "【反派】中年·阴狠威压", "male", "supporting", null),
        VoiceCategorySpec("male_villain_young", "c4af744ffc6645d79be983c1219ebb56", "【反派】年轻·张扬咄咄逼人", "male", "supporting", null),
        VoiceCategorySpec("male_villain_old", "27959c9f76bc48d99f25ef9060c24614", "【反派·老年】苍老阴鸷", "male", "supporting", null),
        VoiceCategorySpec("male_villain_monk", "30fcd408fe5742d29b045b8f6928d6d1", "【反派】青年/中年·和尚或文士型(不限僧人)", "male", "supporting", null),
        VoiceCategorySpec("male_villain_extra1", "d8456df652bb4dc6ba687120065d0be2", "【反派/路人】中老年男性·不限身份", "male", "supporting", null),
        VoiceCategorySpec("male_villain_extra2", "7a02aebcd8f94d8283a02842ce4ddd33", "【反派】温润表象·笑里藏刀", "male", "supporting", null),
        VoiceCategorySpec("male_villain_extra3", "ef430a74cdea46818bdc772e785041ef", "【反派/路人】口音很重(问句/打听语气)", "male", "supporting", null),
        VoiceCategorySpec("male_elder", "71673ece2fe14504ba77a856cfd0c35e", "【老年】苍劲·不限身份", "male", "supporting", null),
        VoiceCategorySpec("male_elder_2", "1a5e6f9daf3d46fab1f8ec76a41ad5fe", "【老年】迟缓慈祥·不限身份", "male", "supporting", null),
        VoiceCategorySpec("male_elder_3", "ba338f30499747298605a25eb18479c2", "【老年·高龄】气若游丝·古风(风烛残年感)", "male", "supporting", null),
        VoiceCategorySpec("male_emperor", "3f3c770b482e475faf8a6811e178f48a", "【上位者/反派】帝王·权臣·雄浑霸气(曹操式音色)", "male", "supporting", null),
        VoiceCategorySpec("male_general", "c2f4acddd5e343e3acba3d434355b8e2", "【男配·上位者】严肃中年·将军/军旅", "male", "supporting", null),
        VoiceCategorySpec("female_lead_gentle", "9a57d4b15e80433da1191abd881ed6ea", "【女主】清冷温柔(仙侠/古风)", "female", "protagonist", null),
        VoiceCategorySpec("female_young", "99b1babeaf7c4f55950eb2c753f78b07", "【女配/女主】青年女性·傲娇知性", "female", "supporting", null),
        VoiceCategorySpec("female_playful", "23e171c3bbaa4642badf9c98ca31835c", "【女配】少女·俏皮可爱", "female", "supporting", null),
        VoiceCategorySpec("female_mature", "8a88ef7d77d748e59879d8994e216e01", "【女配·女主】成熟女性·御姐", "female", "supporting", null),
        VoiceCategorySpec("female_elder", "b2e7d827cc8249919463a5f72b98924f", "【老年女性】慈祥", "female", "supporting", null),
        VoiceCategorySpec("female_child_1", "a8031b6bcf9f424abd98d26b6fbaea55", "【女童】明亮清脆", "female", "supporting", null),
        VoiceCategorySpec("female_child_2", "f82e3885ac22468eb6c773b96f2c5752", "【女童】软糯(萝莉)", "female", "supporting", null),
        VoiceCategorySpec("male_narr_doc", "fa9b1d1006404d01981abb22616af0b5", "【旁白·男】纪录片腔·低沉温暖沉稳(亦可中年男配)", "male", "supporting", null),
        VoiceCategorySpec("male_elder_storyteller", "f72fef8939f54fe8b8b64f312db5e17a", "【老年】低沉苍劲·讲述感(老爷爷/长者旁白)", "male", "supporting", null),
        VoiceCategorySpec("male_narr_doc2", "8545f2bbf2634b05b9296626e8cb5fe1", "【旁白·男】专业纪录片权威·平静圆润(亦可中年男配)", "male", "supporting", null),
        VoiceCategorySpec("male_support_doc", "c44c45fce45443aaa40b7721c01c7c86", "【男配】中年·解说腔·清晰沉稳(旁白/解说/教师)", "male", "supporting", null),
        VoiceCategorySpec("male_young_reader", "10f122007e5540a585fcfdfbcdf11757", "【男配/旁白】青年·专业权威·书籍朗读/引用", "male", "supporting", null),
        VoiceCategorySpec("female_radio_host", "213197c413fa4f158ca451b093914428", "【女配】中年·磁性电台腔(广告/播音/情感节目)", "female", "supporting", null),
        VoiceCategorySpec("female_elegant", "27d841c7fdc449d88a89fbf46b55a28d", "【女配】青年·优雅知性(带口音)", "female", "supporting", null),
        VoiceCategorySpec("female_narr_warm", "d4e76e94763342bea69341524a547ef8", "【旁白·女】中年·温暖圆润(纪录片/旁白)", "female", "supporting", null),
        VoiceCategorySpec("male_lead_steady", "4d8532199a3340f9bf0880bf20afc96a", "【男主】青年·沉稳口语·清晰有力(首选男主)", "male", "protagonist", null),
        VoiceCategorySpec("male_support_steady", "d6a375a1dbe1477790a4e750a7bd4d21", "【男配】中年·沉稳温暖·教学感", "male", "supporting", null),
        VoiceCategorySpec("female_lead_soft", "56a008a4346946f1a4a2301b23ae9970", "【女主】青年·柔和亲切·内心戏", "female", "protagonist", null),
        VoiceCategorySpec("female_big_sister", "bdc493bc80cf4814bdb6080377bfa940", "【女主/女配】青年·知性温暖·大姐姐型", "female", "protagonist", null),
        VoiceCategorySpec("male_news_anchor", "c4654abc438d4821a2c60be83923e4fb", "【男配/旁白】中老年·新闻播音腔·严肃权威", "male", "supporting", null),
        VoiceCategorySpec("male_lead_soft", "530a14adc5bf4189a86ca6af52e234b5", "【男主】青年·柔和温暖·细腻(可男二号)", "male", "protagonist", null),
        VoiceCategorySpec("male_magnetic", "1faf4a0bcc08449d8f2057464b1eab12", "【男配】青年·浑厚磁性·略带沙哑", "male", "supporting", null),
        VoiceCategorySpec("male_passersby", "136f8d4e0d9f4de3b9a100533bf893c6", "【龙套】中年·沉稳口语·路人/街坊", "male", "minor", null),
        VoiceCategorySpec("male_minor_middle", "fb83b809cbae45acaf0d78e71fc7ab09", "【龙套】中年·清晰沉稳·路人/主播/学者", "male", "minor", null),
        VoiceCategorySpec("male_child_playful", "cf7666df6d354b0cb98ece686844da1b", "【童声】男童·活泼明亮(5~8岁)", "male", "supporting", null),
        VoiceCategorySpec("male_villain_lead", "9c7f73f9a94945dfb21e33d43071e2e4", "【反派】中年·沙哑低沉·顶级反派/男二号", "male", "supporting", null),
        VoiceCategorySpec("male_villain_extra4", "5b329a6724d446f58ce3d075f3da7d9c", "【反派】青年/中年·戏剧化张扬", "male", "supporting", null),
        VoiceCategorySpec("female_passersby", "22db8a83d25e453a9eeb417adf21e930", "【龙套】青年·活力甜美·路人", "female", "minor", null),
        VoiceCategorySpec("female_lively", "b5ef4ddc1b9a49e6a4cdbbf8790a3f53", "【女配】少女·灵动明亮·俏皮", "female", "supporting", null),
        VoiceCategorySpec("female_sweet", "510d7514d3f945e3a645706f50d84e8d", "【女配/女主】青年·甜美灵动·柔和", "female", "supporting", null),
        VoiceCategorySpec("female_mature_royal", "292a9d246d4244de8071756db525cf48", "【女主/女配】中年·成熟御姐·圆润平静", "female", "protagonist", null),
        VoiceCategorySpec("female_shrew", "51f8fa0e0c424d0088f3dc70211a45d5", "【女配·反派】青年·刁钻泼辣(大妈/班主任/撒泼女)", "female", "supporting", null),
        VoiceCategorySpec("female_lead_tender", "03506746f08644449b9ea9c78f7faea1", "【女主】青年·轻柔温柔·讲书感", "female", "protagonist", null),
        VoiceCategorySpec("female_lead_affable", "32153ca8aff04850bf01a6fcd861c48c", "【女主/女配】青年·温柔亲切·口语", "female", "protagonist", null),
        VoiceCategorySpec("female_grandma", "4e6f0a72b36e447084e454cdb6d75c36", "【老年女性】温暖慈祥·奶奶", "female", "supporting", null),
        VoiceCategorySpec("male_elder_hoarse", "abc97a84007f4cddb522fe1ab1c0a76f", "【老年】苍老沙哑·低沉(老江湖/长者)", "male", "supporting", null),
        VoiceCategorySpec("female_neutral_villain", "8db9a5abab1f40b1a4e39a72f06fa5c5", "【女配】中性平直·可正可反(反派/旁白皆宜)", "female", "supporting", null),
    )

    val BY_CATEGORY: Map<String, VoiceCategorySpec> = ALL.associateBy { it.category }
    val BY_VOICE_ID: Map<String, VoiceCategorySpec> = ALL.associateBy { it.voiceId }
    val CHARACTER_CATEGORIES: List<VoiceCategorySpec> = ALL.filter { it.category != NARRATOR_CATEGORY }

    fun isValidCategory(category: String?): Boolean = category != null && BY_CATEGORY.containsKey(category)

    fun voiceIdFor(category: String): String =
        BY_CATEGORY[category]?.voiceId ?: throw IllegalArgumentException("Unknown voice category: $category")

    fun speedFor(category: String): Float? = BY_CATEGORY[category]?.speed

    private val FISH_HEX_ID_REGEX = Regex("^[0-9a-fA-F]{32}$")

    /**
     * Normalizes any stored voice identifier (32-hex Fish Audio ID, Cloud DB primary key `sf_<cat>`,
     * Story Forge category key, or legacy placeholder) into a valid Fish Audio `reference_id`.
     */
    fun resolveFishVoiceId(raw: String?, fallback: String = NARRATOR_VOICE_ID): String {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isEmpty()) return fallback
        if (FISH_HEX_ID_REGEX.matches(trimmed)) return trimmed.lowercase()
        BY_CATEGORY[trimmed]?.let { return it.voiceId }
        if (trimmed.startsWith("sf_")) {
            val cat = trimmed.removePrefix("sf_")
            BY_CATEGORY[cat]?.let { return it.voiceId }
        }
        return fallback
    }

    /**
     * Exact 6-way fallback mapping inherited from Engine Lab `voices_pool.fallback_category`.
     */
    fun fallbackCategory(gender: String?, importance: String?): String {
        val g = (gender ?: "unknown").trim().lowercase()
        val imp = (importance ?: "minor").trim().lowercase()
        return when {
            g == "female" && imp == "protagonist" -> "female_lead_gentle"
            g == "female" && imp == "supporting" -> "female_young"
            g == "female" -> "female_mature"
            imp == "protagonist" -> "male_lead_steady"
            imp == "supporting" -> "male_gentle_young"
            else -> "male_young_support"
        }
    }

    /**
     * Compact voice pool block injected into the sparse-annotation system/user prompt.
     */
    fun poolForLlm(): String =
        CHARACTER_CATEGORIES.joinToString("\n") { "${it.category}: ${it.label}" }
}
