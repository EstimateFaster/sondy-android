package sondy.fasite.bluebridge.coreengine

/**
 * Curated 54-voice Alibaba Cloud Model Studio `qwen-audio-3.0-tts-flash` audiobook voice catalog.
 *
 * Design & Provenance:
 * - Every `voiceId` is sourced verbatim from official Alibaba Cloud Model Studio documentation:
 *   - 9 Chinese system voices (`qwen-audio-3.0-tts-flash` system voice table, with official HTTPS `.wav` previews)
 *   - 45 hand-selected Chinese base voices (`qwen-audio-3.0-tts-flash基础音色.xlsx`, 597-voice official catalog)
 * - Role casting taxonomy inspired by Story Forge (MIT License), restructured specifically for
 *   Qwen Audio 3.0 TTS Flash voice characteristics across narrators, protagonists, supporting roles,
 *   youth/children, middle-aged/authority, elders, villains, and distinctive special characters.
 * - Deterministic legacy migration (`LEGACY_CATEGORY_MAP` + `LEGACY_FISH_HEX_MAP`) ensures unfinished
 *   historical books from Fish Audio map each existing character to ONE consistent Qwen voice across
 *   remaining chapters without mid-book voice drift.
 */
data class VoiceCategorySpec(
    val category: String,
    val voiceId: String,
    val displayName: String,
    val label: String,
    val gender: String, // "male" | "female"
    val ageGroup: String, // "儿童" | "少年" | "青年" | "中年" | "老年"
    val tier: String, // "narrator" | "protagonist" | "supporting" | "minor"
    val tags: List<String> = emptyList(),
    val previewUrl: String? = null,
    val narratorEligible: Boolean = false,
    val speed: Float? = null,
)

object VoicePool {
    const val PROVIDER_ID: String = "qwen_tts"
    const val TARGET_MODEL: String = "qwen-audio-3.0-tts-flash"
    const val NARRATOR_CATEGORY: String = "narrator_male"
    const val NARRATOR_VOICE_ID: String = "qwen-audio-3.0-tts-flash-longlangjiluan"
    const val SAFE_FALLBACK_FEMALE_VOICE_ID: String = "longanfengyue"
    const val SAFE_FALLBACK_MALE_VOICE_ID: String = "qwen-audio-3.0-tts-flash-longfengjinhe"

    val ALL: List<VoiceCategorySpec> = listOf(
        // ---- 旁白（6） ----
        VoiceCategorySpec(
            category = "narrator_male",
            voiceId = "qwen-audio-3.0-tts-flash-longlangjiluan",
            displayName = "朗霁 · 沉稳男旁白",
            label = "【旁白】沉稳大气·有声阅读男旁白(默认旁白,不分配给角色)",
            gender = "male",
            ageGroup = "青年",
            tier = "narrator",
            tags = listOf("男声", "旁白", "叙事", "沉稳大气"),
            previewUrl = "https://g-adoc.alcasset.com/media/maas_docs/sfm-cn/zh/files/6a4b3c2d1e0f9016.zip#offset=14131577&csize=183276&method=8&name=longlangjiluan.wav",
            narratorEligible = true,
        ),
        VoiceCategorySpec(
            category = "narrator_male_deep",
            voiceId = "qwen-audio-3.0-tts-flash-longyimuling",
            displayName = "暮凌 · 厚重男旁白",
            label = "【旁白·男】沉稳有力·史诗/悬疑/厚重叙事(亦可中年男配)",
            gender = "male",
            ageGroup = "中年",
            tier = "narrator",
            tags = listOf("男声", "旁白", "叙事", "沉稳有力"),
            previewUrl = "https://g-adoc.alcasset.com/media/maas_docs/sfm-cn/zh/files/6a4b3c2d1e0f9016.zip#offset=95180982&csize=196717&method=8&name=longyimuling.wav",
            narratorEligible = true,
        ),
        VoiceCategorySpec(
            category = "narrator_male_calm",
            voiceId = "qwen-audio-3.0-tts-flash-longrongtaolian",
            displayName = "桃涟 · 冷静男旁白",
            label = "【旁白·男】冷静沉稳·理性克制/推理悬疑旁白(亦可男配)",
            gender = "male",
            ageGroup = "中年",
            tier = "narrator",
            tags = listOf("男声", "旁白", "叙事", "冷静沉稳"),
            previewUrl = "https://g-adoc.alcasset.com/media/maas_docs/sfm-cn/zh/files/6a4b3c2d1e0f9016.zip#offset=77963368&csize=254697&method=8&name=longrongtaolian.wav",
            narratorEligible = true,
        ),
        VoiceCategorySpec(
            category = "narrator_female",
            voiceId = "qwen-audio-3.0-tts-flash-longchengzhiyan",
            displayName = "芷燕 · 大气女旁白",
            label = "【旁白·女】沉稳大气·通用有声书女旁白",
            gender = "female",
            ageGroup = "青年",
            tier = "narrator",
            tags = listOf("女声", "旁白", "叙事", "沉稳大气"),
            previewUrl = "https://g-adoc.alcasset.com/media/maas_docs/sfm-cn/zh/files/6a4b3c2d1e0f9016.zip#offset=43954235&csize=235994&method=8&name=longchengzhiyan.wav",
            narratorEligible = true,
        ),
        VoiceCategorySpec(
            category = "narrator_female_warm",
            voiceId = "longanfengyue",
            displayName = "龙安风悦 · 温润女旁白",
            label = "【旁白·女】自然亲切·温暖情感/都市叙事旁白(系统音色)",
            gender = "female",
            ageGroup = "青年",
            tier = "narrator",
            tags = listOf("女声", "旁白", "叙事", "自然亲切"),
            previewUrl = "https://help-static-aliyun-doc.aliyuncs.com/file-manage-files/zh-CN/20260706/djxajf/03_longanfengyue.wav",
            narratorEligible = true,
        ),
        VoiceCategorySpec(
            category = "narrator_elder",
            voiceId = "qwen-audio-3.0-tts-flash-longlingzhixing",
            displayName = "芷杏 · 评书长者旁白",
            label = "【旁白·老年】浑厚沉稳·历史/古风长者讲书感",
            gender = "male",
            ageGroup = "老年",
            tier = "narrator",
            tags = listOf("男声", "旁白", "老年", "浑厚沉稳"),
            previewUrl = "https://g-adoc.alcasset.com/media/maas_docs/sfm-cn/zh/files/6a4b3c2d1e0f9016.zip#offset=4354004&csize=321740&method=8&name=longlingzhixing.wav",
            narratorEligible = true,
        ),

        // ---- 男主（6） ----
        VoiceCategorySpec(
            category = "male_lead_steady",
            voiceId = "qwen-audio-3.0-tts-flash-longfengjinhe",
            displayName = "瑾鹤 · 沉稳男主",
            label = "【男主】青年·沉稳大气·清晰有力(首选男主)",
            gender = "male",
            ageGroup = "青年",
            tier = "protagonist",
            tags = listOf("男声", "男主", "对白", "沉稳大气"),
            previewUrl = "https://g-adoc.alcasset.com/media/maas_docs/sfm-cn/zh/files/6a4b3c2d1e0f9016.zip#offset=155784972&csize=220714&method=8&name=longfengjinhe.wav",
            narratorEligible = true,
        ),
        VoiceCategorySpec(
            category = "male_lead_heroic",
            voiceId = "qwen-audio-3.0-tts-flash-longjiquexue",
            displayName = "鹊雪 · 侠气男主",
            label = "【男主】青年·侠骨柔情·仙侠/武侠/古风主角",
            gender = "male",
            ageGroup = "青年",
            tier = "protagonist",
            tags = listOf("男声", "男主", "古风", "侠骨柔情"),
            previewUrl = "https://g-adoc.alcasset.com/media/maas_docs/sfm-cn/zh/files/6a4b3c2d1e0f9016.zip#offset=3779337&csize=216440&method=8&name=longjiquexue.wav",
        ),
        VoiceCategorySpec(
            category = "male_lead_magnetic",
            voiceId = "qwen-audio-3.0-tts-flash-longsonglinwang",
            displayName = "麟望 · 磁性男主",
            label = "【男主】成熟·温润磁性·内敛深沉/霸总/精英男主",
            gender = "male",
            ageGroup = "中年",
            tier = "protagonist",
            tags = listOf("男声", "男主", "温润磁性"),
            previewUrl = "https://g-adoc.alcasset.com/media/maas_docs/sfm-cn/zh/files/6a4b3c2d1e0f9016.zip#offset=99922965&csize=200006&method=8&name=longsonglinwang.wav",
            narratorEligible = true,
        ),
        VoiceCategorySpec(
            category = "male_lead_warm",
            voiceId = "qwen-audio-3.0-tts-flash-longyanzhihui",
            displayName = "芷晖 · 温润男主",
            label = "【男主】青年·温润磁性·细腻深情/都市情感主角",
            gender = "male",
            ageGroup = "青年",
            tier = "protagonist",
            tags = listOf("男声", "男主", "温润", "深情"),
            previewUrl = "https://g-adoc.alcasset.com/media/maas_docs/sfm-cn/zh/files/6a4b3c2d1e0f9016.zip#offset=127330589&csize=185487&method=8&name=longyanzhihui.wav",
        ),
        VoiceCategorySpec(
            category = "male_lead_scholar",
            voiceId = "qwen-audio-3.0-tts-flash-longhexiaoxuan",
            displayName = "潇璇 · 书卷男主",
            label = "【男主】文雅书卷·谋士/文人/温雅公子(亦可男配)",
            gender = "male",
            ageGroup = "中年",
            tier = "protagonist",
            tags = listOf("男声", "男主", "古风", "文雅书卷"),
            previewUrl = "https://g-adoc.alcasset.com/media/maas_docs/sfm-cn/zh/files/6a4b3c2d1e0f9016.zip#offset=16098841&csize=220723&method=8&name=longhexiaoxuan.wav",
        ),
        VoiceCategorySpec(
            category = "male_lead_youth",
            voiceId = "qwen-audio-3.0-tts-flash-longlanxiaqing",
            displayName = "霞晴 · 少年感男主",
            label = "【男主·少年】22岁·温润暖男·清朗阳光少年主角",
            gender = "male",
            ageGroup = "青年",
            tier = "protagonist",
            tags = listOf("男声", "男主", "少年", "温润暖男"),
            previewUrl = "https://g-adoc.alcasset.com/media/maas_docs/sfm-cn/zh/files/6a4b3c2d1e0f9016.zip#offset=75576548&csize=154854&method=8&name=longlanxiaqing.wav",
        ),

        // ---- 女主（6） ----
        VoiceCategorySpec(
            category = "female_lead_gentle",
            voiceId = "qwen-audio-3.0-tts-flash-longyujunxuan",
            displayName = "珺萱 · 温柔坚韧女主",
            label = "【女主】青年·温柔坚韧·古风/现代首选女主",
            gender = "female",
            ageGroup = "青年",
            tier = "protagonist",
            tags = listOf("女声", "女主", "对白", "温柔坚韧"),
            previewUrl = "https://g-adoc.alcasset.com/media/maas_docs/sfm-cn/zh/files/6a4b3c2d1e0f9016.zip#offset=202217655&csize=220572&method=8&name=longyujunxuan.wav",
        ),
        VoiceCategorySpec(
            category = "female_lead_soft",
            voiceId = "qwen-audio-3.0-tts-flash-longxumoxiao",
            displayName = "沫晓 · 细腻柔情女主",
            label = "【女主】青年·温柔细腻·内心戏/柔美情感女主",
            gender = "female",
            ageGroup = "青年",
            tier = "protagonist",
            tags = listOf("女声", "女主", "温柔细腻"),
            previewUrl = "https://g-adoc.alcasset.com/media/maas_docs/sfm-cn/zh/files/6a4b3c2d1e0f9016.zip#offset=202438350&csize=225470&method=8&name=longxumoxiao.wav",
        ),
        VoiceCategorySpec(
            category = "female_lead_noble",
            voiceId = "qwen-audio-3.0-tts-flash-longxueyuxia",
            displayName = "瑜霞 · 温雅端庄女主",
            label = "【女主】青年·温雅端庄·大家闺秀/世家贵女",
            gender = "female",
            ageGroup = "青年",
            tier = "protagonist",
            tags = listOf("女声", "女主", "端庄", "古风"),
            previewUrl = "https://g-adoc.alcasset.com/media/maas_docs/sfm-cn/zh/files/6a4b3c2d1e0f9016.zip#offset=32802833&csize=203981&method=8&name=longxueyuxia.wav",
        ),
        VoiceCategorySpec(
            category = "female_lead_cool",
            voiceId = "qwen-audio-3.0-tts-flash-longshuangchexiao",
            displayName = "澈霄 · 清冷傲娇女主",
            label = "【女主】青年·傲娇闺秀·清冷聪慧/仙侠女主",
            gender = "female",
            ageGroup = "青年",
            tier = "protagonist",
            tags = listOf("女声", "女主", "清冷", "古风"),
            previewUrl = "https://g-adoc.alcasset.com/media/maas_docs/sfm-cn/zh/files/6a4b3c2d1e0f9016.zip#offset=181009716&csize=243951&method=8&name=longshuangchexiao.wav",
        ),
        VoiceCategorySpec(
            category = "female_lead_mature",
            voiceId = "qwen-audio-3.0-tts-flash-longmohuiling",
            displayName = "晖翎 · 御姐女主",
            label = "【女主/女配】御姐成熟·干练果决/大女主",
            gender = "female",
            ageGroup = "青年",
            tier = "protagonist",
            tags = listOf("女声", "女主", "御姐", "成熟"),
            previewUrl = "https://g-adoc.alcasset.com/media/maas_docs/sfm-cn/zh/files/6a4b3c2d1e0f9016.zip#offset=206316966&csize=216517&method=8&name=longmohuiling.wav",
        ),
        VoiceCategorySpec(
            category = "female_lead_lively",
            voiceId = "longanhuan_v3.6",
            displayName = "龙安欢 · 元气女主",
            label = "【女主/女配】青年·活泼元气·明朗灵动主角(系统音色)",
            gender = "female",
            ageGroup = "青年",
            tier = "protagonist",
            tags = listOf("女声", "女主", "活泼", "对白"),
            previewUrl = "https://help-static-aliyun-doc.aliyuncs.com/file-manage-files/zh-CN/20260706/glwaer/09_longanhuan.wav",
        ),

        // ---- 男配 / 龙套（8） ----
        VoiceCategorySpec(
            category = "male_support_bright",
            voiceId = "qwen-audio-3.0-tts-flash-longyingsongliu",
            displayName = "松柳 · 爽朗兄长",
            label = "【男配】青年·爽朗利落·挚友/兄长/豪爽同门",
            gender = "male",
            ageGroup = "青年",
            tier = "supporting",
            tags = listOf("男声", "男配", "爽朗利落"),
            previewUrl = "https://g-adoc.alcasset.com/media/maas_docs/sfm-cn/zh/files/6a4b3c2d1e0f9016.zip#offset=141528331&csize=119382&method=8&name=longyingsongliu.wav",
        ),
        VoiceCategorySpec(
            category = "male_support_gentle",
            voiceId = "qwen-audio-3.0-tts-flash-longbaikehui",
            displayName = "珂晦 · 知心男配",
            label = "【男配】青年·成熟知心·温和体贴/守护型男二",
            gender = "male",
            ageGroup = "青年",
            tier = "supporting",
            tags = listOf("男声", "男配", "知心", "温柔"),
            previewUrl = "https://g-adoc.alcasset.com/media/maas_docs/sfm-cn/zh/files/6a4b3c2d1e0f9016.zip#offset=104274682&csize=243895&method=8&name=longbaikehui.wav",
        ),
        VoiceCategorySpec(
            category = "male_support_wuxia",
            voiceId = "qwen-audio-3.0-tts-flash-longlianliusong",
            displayName = "柳松 · 侠客少侠",
            label = "【男配】青年·侠气武侠·剑客/护卫/江湖豪客",
            gender = "male",
            ageGroup = "青年",
            tier = "supporting",
            tags = listOf("男声", "男配", "侠气", "武侠"),
            previewUrl = "https://g-adoc.alcasset.com/media/maas_docs/sfm-cn/zh/files/6a4b3c2d1e0f9016.zip#offset=196922083&csize=178263&method=8&name=longlianliusong.wav",
        ),
        VoiceCategorySpec(
            category = "male_support_calm",
            voiceId = "qwen-audio-3.0-tts-flash-longyanfengying",
            displayName = "枫莹 · 冷静男配",
            label = "【男配】青年·冷静沉稳·理性谋士/冷面侍卫",
            gender = "male",
            ageGroup = "青年",
            tier = "supporting",
            tags = listOf("男声", "男配", "冷静沉稳"),
            previewUrl = "https://g-adoc.alcasset.com/media/maas_docs/sfm-cn/zh/files/6a4b3c2d1e0f9016.zip#offset=28033398&csize=248295&method=8&name=longyanfengying.wav",
        ),
        VoiceCategorySpec(
            category = "male_support_melancholy",
            voiceId = "qwen-audio-3.0-tts-flash-longlianchuanzhu",
            displayName = "川竹 · 忧郁深沉",
            label = "【男配】中年·忧郁深沉·落魄高手/隐忍角色",
            gender = "male",
            ageGroup = "中年",
            tier = "supporting",
            tags = listOf("男声", "男配", "忧郁深沉"),
            previewUrl = "https://g-adoc.alcasset.com/media/maas_docs/sfm-cn/zh/files/6a4b3c2d1e0f9016.zip#offset=212973066&csize=130689&method=8&name=longlianchuanzhu.wav",
        ),
        VoiceCategorySpec(
            category = "male_support_humorous",
            voiceId = "qwen-audio-3.0-tts-flash-longyiqinhui",
            displayName = "琴晖 · 憨萌搞笑",
            label = "【男配】青年·憨萌逗趣·喜剧担当/活宝跟班",
            gender = "male",
            ageGroup = "青年",
            tier = "supporting",
            tags = listOf("男声", "男配", "搞笑", "逗趣"),
            previewUrl = "https://g-adoc.alcasset.com/media/maas_docs/sfm-cn/zh/files/6a4b3c2d1e0f9016.zip#offset=148121853&csize=150224&method=8&name=longyiqinhui.wav",
        ),
        VoiceCategorySpec(
            category = "male_passersby",
            voiceId = "qwen-audio-3.0-tts-flash-longyingshuocan",
            displayName = "朔璨 · 青年路人",
            label = "【龙套】青年·温稳沉着·侍从/伙计/青年路人",
            gender = "male",
            ageGroup = "青年",
            tier = "minor",
            tags = listOf("男声", "龙套", "青年"),
            previewUrl = "https://g-adoc.alcasset.com/media/maas_docs/sfm-cn/zh/files/6a4b3c2d1e0f9016.zip#offset=186630542&csize=205368&method=8&name=longyingshuocan.wav",
        ),
        VoiceCategorySpec(
            category = "male_minor_middle",
            voiceId = "qwen-audio-3.0-tts-flash-longliannirong",
            displayName = "霓蓉 · 中年路人",
            label = "【龙套】中年·平稳陈述·掌柜/街坊/中年路人",
            gender = "male",
            ageGroup = "中年",
            tier = "minor",
            tags = listOf("男声", "龙套", "中年"),
            previewUrl = "https://g-adoc.alcasset.com/media/maas_docs/sfm-cn/zh/files/6a4b3c2d1e0f9016.zip#offset=132367012&csize=139188&method=8&name=longliannirong.wav",
        ),

        // ---- 女配 / 龙套（8） ----
        VoiceCategorySpec(
            category = "female_sweet",
            voiceId = "longanlingxi",
            displayName = "龙安灵希 · 甜美女配",
            label = "【女配】青年·可爱甜美·娇俏妹妹/贴心侍女(系统音色)",
            gender = "female",
            ageGroup = "青年",
            tier = "supporting",
            tags = listOf("女声", "女配", "甜美", "对白"),
            previewUrl = "https://help-static-aliyun-doc.aliyuncs.com/file-manage-files/zh-CN/20260706/pfkypj/05_longanlingxi.wav",
        ),
        VoiceCategorySpec(
            category = "female_lively",
            voiceId = "longanxiaoxin",
            displayName = "龙安小昕 · 活泼女配",
            label = "【女配】少女·亲切活泼·鬼马精灵/爽朗闺蜜(系统音色)",
            gender = "female",
            ageGroup = "青年",
            tier = "supporting",
            tags = listOf("女声", "女配", "活泼", "对白"),
            previewUrl = "https://help-static-aliyun-doc.aliyuncs.com/file-manage-files/zh-CN/20260706/msjxqk/07_longanxiaoxin.wav",
        ),
        VoiceCategorySpec(
            category = "female_big_sister",
            voiceId = "qwen-audio-3.0-tts-flash-longluanxuanling",
            displayName = "萱凌 · 温柔姐姐",
            label = "【女配】青年·温柔姐姐·知性师姐/长姐",
            gender = "female",
            ageGroup = "青年",
            tier = "supporting",
            tags = listOf("女声", "女配", "温柔", "姐姐"),
            previewUrl = "https://g-adoc.alcasset.com/media/maas_docs/sfm-cn/zh/files/6a4b3c2d1e0f9016.zip#offset=89576641&csize=225126&method=8&name=longluanxuanling.wav",
        ),
        VoiceCategorySpec(
            category = "female_royal",
            voiceId = "longanyuanfei",
            displayName = "龙安元妃 · 高傲贵妃",
            label = "【女配/上位者】成熟·高傲妃子·冷艳贵妇/权贵女(系统音色)",
            gender = "female",
            ageGroup = "青年",
            tier = "supporting",
            tags = listOf("女声", "女配", "高傲", "宫廷"),
            previewUrl = "https://help-static-aliyun-doc.aliyuncs.com/file-manage-files/zh-CN/20260706/lnyaxv/04_longanyuanfei.wav",
        ),
        VoiceCategorySpec(
            category = "female_sword",
            voiceId = "qwen-audio-3.0-tts-flash-longlianyunxia",
            displayName = "云霞 · 凌厉女侠",
            label = "【女配】青年·凌厉剑气·女侠/冷峻女杀手/女将",
            gender = "female",
            ageGroup = "青年",
            tier = "supporting",
            tags = listOf("女声", "女配", "凌厉", "武侠"),
            previewUrl = "https://g-adoc.alcasset.com/media/maas_docs/sfm-cn/zh/files/6a4b3c2d1e0f9016.zip#offset=208437439&csize=126280&method=8&name=longlianyunxia.wav",
        ),
        VoiceCategorySpec(
            category = "female_delicate",
            voiceId = "qwen-audio-3.0-tts-flash-longyuxiangzhi",
            displayName = "湘芷 · 柔弱少女",
            label = "【女配】青年·柔弱楚楚·病弱/楚楚可怜角色",
            gender = "female",
            ageGroup = "青年",
            tier = "supporting",
            tags = listOf("女声", "女配", "柔弱"),
            previewUrl = "https://g-adoc.alcasset.com/media/maas_docs/sfm-cn/zh/files/6a4b3c2d1e0f9016.zip#offset=46452608&csize=236099&method=8&name=longyuxiangzhi.wav",
        ),
        VoiceCategorySpec(
            category = "female_mature",
            voiceId = "qwen-audio-3.0-tts-flash-longyixuanjun",
            displayName = "暄珺 · 成熟妇人",
            label = "【女配】中年·成熟沉稳·母亲/掌事/夫人",
            gender = "female",
            ageGroup = "中年",
            tier = "supporting",
            tags = listOf("女声", "女配", "中年", "成熟沉稳"),
            previewUrl = "https://g-adoc.alcasset.com/media/maas_docs/sfm-cn/zh/files/6a4b3c2d1e0f9016.zip#offset=72435014&csize=196845&method=8&name=longyixuanjun.wav",
        ),
        VoiceCategorySpec(
            category = "female_passersby",
            voiceId = "qwen-audio-3.0-tts-flash-longlanghongmo",
            displayName = "虹沫 · 青年女路人",
            label = "【龙套】青年·温柔亲和·侍女/店员/女性路人",
            gender = "female",
            ageGroup = "青年",
            tier = "minor",
            tags = listOf("女声", "龙套", "亲和"),
            previewUrl = "https://g-adoc.alcasset.com/media/maas_docs/sfm-cn/zh/files/6a4b3c2d1e0f9016.zip#offset=147530831&csize=202752&method=8&name=longlanghongmo.wav",
        ),

        // ---- 少年 / 少女 / 儿童（6） ----
        VoiceCategorySpec(
            category = "male_child",
            voiceId = "longjielidou_v3.6",
            displayName = "龙杰力豆 · 天真男童",
            label = "【童声】5岁·天真男童·幼童/萌娃(系统音色)",
            gender = "male",
            ageGroup = "儿童",
            tier = "supporting",
            tags = listOf("男声", "儿童", "少年", "天真"),
            previewUrl = "https://help-static-aliyun-doc.aliyuncs.com/file-manage-files/zh-CN/20260706/wirytn/08_longjielidou.wav",
        ),
        VoiceCategorySpec(
            category = "female_child",
            voiceId = "longpaopao_v3.6",
            displayName = "龙泡泡 · 软糯女童",
            label = "【童声】5岁·软糯可爱女童·小萝莉/幼女(系统音色)",
            gender = "female",
            ageGroup = "儿童",
            tier = "supporting",
            tags = listOf("女声", "儿童", "少年", "软糯可爱"),
            previewUrl = "https://help-static-aliyun-doc.aliyuncs.com/file-manage-files/zh-CN/20260706/nrgkjo/13_longpaopao.wav",
        ),
        VoiceCategorySpec(
            category = "male_boy_playful",
            voiceId = "longhuohuo_v3.6",
            displayName = "龙火火 · 顽皮少年",
            label = "【少年】8~12岁·顽皮少年·机灵小厮/调皮男孩(系统音色)",
            gender = "male",
            ageGroup = "少年",
            tier = "supporting",
            tags = listOf("男声", "少年", "儿童", "顽皮"),
            previewUrl = "https://help-static-aliyun-doc.aliyuncs.com/file-manage-files/zh-CN/20260706/efdgqh/11_longhuohuo.wav",
        ),
        VoiceCategorySpec(
            category = "male_teen",
            voiceId = "qwen-audio-3.0-tts-flash-longmofengshuo",
            displayName = "风烁 · 少年英才",
            label = "【少年】13~17岁·自信从容·少年弟子/青涩少年",
            gender = "male",
            ageGroup = "少年",
            tier = "supporting",
            tags = listOf("男声", "少年", "自信从容"),
            previewUrl = "https://g-adoc.alcasset.com/media/maas_docs/sfm-cn/zh/files/6a4b3c2d1e0f9016.zip#offset=210167350&csize=139753&method=8&name=longmofengshuo.wav",
        ),
        VoiceCategorySpec(
            category = "female_teen",
            voiceId = "qwen-audio-3.0-tts-flash-longhecherong",
            displayName = "澈蓉 · 清亮少女",
            label = "【少女】14~17岁·清亮明朗·灵动少女",
            gender = "female",
            ageGroup = "少年",
            tier = "supporting",
            tags = listOf("女声", "少年", "清亮明朗"),
            previewUrl = "https://g-adoc.alcasset.com/media/maas_docs/sfm-cn/zh/files/6a4b3c2d1e0f9016.zip#offset=112122585&csize=231852&method=8&name=longhecherong.wav",
        ),
        VoiceCategorySpec(
            category = "female_teen_lively",
            voiceId = "qwen-audio-3.0-tts-flash-longyixiangcheng",
            displayName = "湘澄 · 灵动少女",
            label = "【少女】18~20岁·活泼灵动·青春少女",
            gender = "female",
            ageGroup = "少年",
            tier = "supporting",
            tags = listOf("女声", "少年", "活泼灵动"),
            previewUrl = "https://g-adoc.alcasset.com/media/maas_docs/sfm-cn/zh/files/6a4b3c2d1e0f9016.zip#offset=144630252&csize=197190&method=8&name=longyixiangcheng.wav",
        ),

        // ---- 中年 / 威严 / 老年（6） ----
        VoiceCategorySpec(
            category = "male_middle_authority",
            voiceId = "qwen-audio-3.0-tts-flash-longlangmoyue",
            displayName = "沫玥 · 威严长辈",
            label = "【中年·上位者】42岁·沉稳内敛·父亲/掌门/长辈",
            gender = "male",
            ageGroup = "中年",
            tier = "supporting",
            tags = listOf("男声", "中年", "威严", "沉稳内敛"),
            previewUrl = "https://g-adoc.alcasset.com/media/maas_docs/sfm-cn/zh/files/6a4b3c2d1e0f9016.zip#offset=207601641&csize=243966&method=8&name=longlangmoyue.wav",
        ),
        VoiceCategorySpec(
            category = "male_emperor",
            voiceId = "qwen-audio-3.0-tts-flash-longlanjunrui",
            displayName = "珺蕊 · 帝王权臣",
            label = "【上位者】中年·浑厚沉稳·帝王/权臣/霸主",
            gender = "male",
            ageGroup = "中年",
            tier = "supporting",
            tags = listOf("男声", "中年", "威严", "浑厚沉稳"),
            previewUrl = "https://g-adoc.alcasset.com/media/maas_docs/sfm-cn/zh/files/6a4b3c2d1e0f9016.zip#offset=143889738&csize=280085&method=8&name=longlanjunrui.wav",
        ),
        VoiceCategorySpec(
            category = "male_general",
            voiceId = "qwen-audio-3.0-tts-flash-longqingyanyun",
            displayName = "焱云 · 铁血将军",
            label = "【中年·武将】42岁·侠气豪迈·将军/军旅/豪侠前辈",
            gender = "male",
            ageGroup = "中年",
            tier = "supporting",
            tags = listOf("男声", "中年", "威严", "侠气"),
            previewUrl = "https://g-adoc.alcasset.com/media/maas_docs/sfm-cn/zh/files/6a4b3c2d1e0f9016.zip#offset=181621558&csize=132842&method=8&name=longqingyanyun.wav",
        ),
        VoiceCategorySpec(
            category = "male_elder",
            voiceId = "qwen-audio-3.0-tts-flash-longxintaofeng",
            displayName = "桃凤 · 苍劲老者",
            label = "【老年】58岁·浑厚沉稳·德高望重长老/老爷爷",
            gender = "male",
            ageGroup = "老年",
            tier = "supporting",
            tags = listOf("男声", "老年", "浑厚沉稳"),
            previewUrl = "https://g-adoc.alcasset.com/media/maas_docs/sfm-cn/zh/files/6a4b3c2d1e0f9016.zip#offset=118185052&csize=220957&method=8&name=longxintaofeng.wav",
        ),
        VoiceCategorySpec(
            category = "female_grandma",
            voiceId = "qwen-audio-3.0-tts-flash-longyiqinghui",
            displayName = "晴晦 · 慈祥祖母",
            label = "【老年女性】60岁·慈祥祖母·老夫人/奶奶",
            gender = "female",
            ageGroup = "老年",
            tier = "supporting",
            tags = listOf("女声", "老年", "慈祥"),
            previewUrl = "https://g-adoc.alcasset.com/media/maas_docs/sfm-cn/zh/files/6a4b3c2d1e0f9016.zip#offset=23281884&csize=251832&method=8&name=longyiqinghui.wav",
        ),
        VoiceCategorySpec(
            category = "male_uncle_dialect",
            voiceId = "longchuanshu_v3.6",
            displayName = "龙川叔 · 市井大叔",
            label = "【中年·市井】40岁·川普大叔·市井江湖/客栈老板/诙谐大叔(系统音色)",
            gender = "male",
            ageGroup = "中年",
            tier = "supporting",
            tags = listOf("男声", "中年", "特色", "方言"),
            previewUrl = "https://help-static-aliyun-doc.aliyuncs.com/file-manage-files/zh-CN/20260706/makxfd/12_longchuanshu.wav",
        ),

        // ---- 反派与特殊角色（8） ----
        VoiceCategorySpec(
            category = "male_villain_scheming",
            voiceId = "qwen-audio-3.0-tts-flash-longchuanyingyue",
            displayName = "樱玥 · 腹黑反派",
            label = "【反派】中年·腹黑深沉·城府极深/阴谋家/大反派",
            gender = "male",
            ageGroup = "中年",
            tier = "supporting",
            tags = listOf("男声", "反派", "腹黑深沉"),
            previewUrl = "https://g-adoc.alcasset.com/media/maas_docs/sfm-cn/zh/files/6a4b3c2d1e0f9016.zip#offset=110805132&csize=161501&method=8&name=longchuanyingyue.wav",
        ),
        VoiceCategorySpec(
            category = "male_villain_arrogant",
            voiceId = "qwen-audio-3.0-tts-flash-longtingheqing",
            displayName = "鹤晴 · 狂傲反派",
            label = "【反派】青年·不屑倨傲·嚣张纨绔/狂傲对手",
            gender = "male",
            ageGroup = "青年",
            tier = "supporting",
            tags = listOf("男声", "反派", "不屑倨傲"),
            previewUrl = "https://g-adoc.alcasset.com/media/maas_docs/sfm-cn/zh/files/6a4b3c2d1e0f9016.zip#offset=73393584&csize=105647&method=8&name=longtingheqing.wav",
        ),
        VoiceCategorySpec(
            category = "male_villain_sharp",
            voiceId = "qwen-audio-3.0-tts-flash-longxilingxuan",
            displayName = "凌璇 · 犀利反派",
            label = "【反派】青年·不满犀利·刻薄尖锐/阴鸷反派",
            gender = "male",
            ageGroup = "青年",
            tier = "supporting",
            tags = listOf("男声", "反派", "犀利"),
            previewUrl = "https://g-adoc.alcasset.com/media/maas_docs/sfm-cn/zh/files/6a4b3c2d1e0f9016.zip#offset=49354182&csize=120250&method=8&name=longxilingxuan.wav",
        ),
        VoiceCategorySpec(
            category = "female_villain_ruthless",
            voiceId = "qwen-audio-3.0-tts-flash-longyiyulu",
            displayName = "羽露 · 阴狠女反派",
            label = "【反派·女】青年·阴狠毒辣·蛇蝎美人/狠辣反派",
            gender = "female",
            ageGroup = "青年",
            tier = "supporting",
            tags = listOf("女声", "反派", "阴狠毒辣"),
            previewUrl = "https://g-adoc.alcasset.com/media/maas_docs/sfm-cn/zh/files/6a4b3c2d1e0f9016.zip#offset=69800725&csize=175935&method=8&name=longyiyulu.wav",
        ),
        VoiceCategorySpec(
            category = "female_villain_dominant",
            voiceId = "qwen-audio-3.0-tts-flash-longxuanchengdie",
            displayName = "澄蝶 · 强势霸气女",
            label = "【反派/上位者·女】青年·强势霸气·女帝/魔教圣女/强硬对手",
            gender = "female",
            ageGroup = "青年",
            tier = "supporting",
            tags = listOf("女声", "反派", "强势霸气"),
            previewUrl = "https://g-adoc.alcasset.com/media/maas_docs/sfm-cn/zh/files/6a4b3c2d1e0f9016.zip#offset=120752510&csize=127141&method=8&name=longxuanchengdie.wav",
        ),
        VoiceCategorySpec(
            category = "special_mystic_elder",
            voiceId = "qwen-audio-3.0-tts-flash-longyuhongche",
            displayName = "鸿澈 · 神秘术士",
            label = "【特殊·老年】72岁·神秘术士·算命婆/巫师/诡谲高人",
            gender = "female",
            ageGroup = "老年",
            tier = "supporting",
            tags = listOf("女声", "老年", "特色", "神秘术士"),
            previewUrl = "https://g-adoc.alcasset.com/media/maas_docs/sfm-cn/zh/files/6a4b3c2d1e0f9016.zip#offset=126559319&csize=211972&method=8&name=longyuhongche.wav",
        ),
        VoiceCategorySpec(
            category = "special_opera_elder",
            voiceId = "qwen-audio-3.0-tts-flash-longchengtaolian",
            displayName = "桃莲 · 戏腔老者",
            label = "【特殊·老年】70岁·灵动戏腔·怪老头/说书人/奇人异士",
            gender = "male",
            ageGroup = "老年",
            tier = "supporting",
            tags = listOf("男声", "老年", "特色", "戏腔"),
            previewUrl = "https://g-adoc.alcasset.com/media/maas_docs/sfm-cn/zh/files/6a4b3c2d1e0f9016.zip#offset=213687678&csize=194566&method=8&name=longchengtaolian.wav",
        ),
        VoiceCategorySpec(
            category = "special_eerie",
            voiceId = "qwen-audio-3.0-tts-flash-longlanbaixian",
            displayName = "柏弦 · 惊悚诡谲",
            label = "【特殊·悬疑】少女·惊悚恐怖·灵异/诡异/阴森角色",
            gender = "female",
            ageGroup = "少年",
            tier = "supporting",
            tags = listOf("女声", "反派", "特色", "惊悚"),
            previewUrl = "https://g-adoc.alcasset.com/media/maas_docs/sfm-cn/zh/files/6a4b3c2d1e0f9016.zip#offset=122805558&csize=148286&method=8&name=longlanbaixian.wav",
        ),
    )

    val BY_CATEGORY: Map<String, VoiceCategorySpec> = ALL.associateBy { it.category }
    val BY_VOICE_ID: Map<String, VoiceCategorySpec> = ALL.associateBy { it.voiceId }
    val CHARACTER_CATEGORIES: List<VoiceCategorySpec> = ALL.filter { it.category != NARRATOR_CATEGORY }

    /**
     * Deterministic mapping from legacy Fish Audio / Story Forge 63-category keys to the closest
     * Qwen 3.0 TTS Flash category so unfinished historical books never lose voice consistency.
     */
    val LEGACY_CATEGORY_MAP: Map<String, String> = mapOf(
        "narrator_male" to "narrator_male",
        "male_lead_serious" to "male_lead_magnetic",
        "male_lead_warm" to "male_lead_warm",
        "male_weak" to "male_lead_scholar",
        "male_youth_18" to "male_lead_youth",
        "male_gentle_young" to "male_support_gentle",
        "male_brother" to "male_support_bright",
        "male_young_master" to "male_villain_arrogant",
        "male_young_support" to "male_passersby",
        "male_middle" to "male_middle_authority",
        "male_middle_accent" to "male_uncle_dialect",
        "male_feminine" to "male_lead_youth",
        "male_brother_17" to "male_teen",
        "male_youth" to "male_teen",
        "male_villain" to "male_villain_scheming",
        "male_villain_young" to "male_villain_arrogant",
        "male_villain_old" to "special_opera_elder",
        "male_villain_monk" to "male_villain_scheming",
        "male_villain_extra1" to "male_villain_sharp",
        "male_villain_extra2" to "male_villain_scheming",
        "male_villain_extra3" to "male_uncle_dialect",
        "male_elder" to "male_elder",
        "male_elder_2" to "narrator_elder",
        "male_elder_3" to "special_opera_elder",
        "male_emperor" to "male_emperor",
        "male_general" to "male_general",
        "female_lead_gentle" to "female_lead_gentle",
        "female_young" to "female_lead_cool",
        "female_playful" to "female_lively",
        "female_mature" to "female_mature",
        "female_elder" to "female_grandma",
        "female_child_1" to "female_child",
        "female_child_2" to "female_child",
        "male_narr_doc" to "narrator_male_deep",
        "male_elder_storyteller" to "narrator_elder",
        "male_narr_doc2" to "narrator_male_calm",
        "male_support_doc" to "male_middle_authority",
        "male_young_reader" to "male_support_calm",
        "female_radio_host" to "narrator_female_warm",
        "female_elegant" to "female_lead_noble",
        "female_narr_warm" to "narrator_female_warm",
        "male_lead_steady" to "male_lead_steady",
        "male_support_steady" to "male_support_calm",
        "female_lead_soft" to "female_lead_soft",
        "female_big_sister" to "female_big_sister",
        "male_news_anchor" to "narrator_male_calm",
        "male_lead_soft" to "male_lead_warm",
        "male_magnetic" to "male_lead_magnetic",
        "male_passersby" to "male_passersby",
        "male_minor_middle" to "male_minor_middle",
        "male_child_playful" to "male_boy_playful",
        "male_villain_lead" to "male_villain_scheming",
        "male_villain_extra4" to "male_villain_sharp",
        "female_passersby" to "female_passersby",
        "female_lively" to "female_lively",
        "female_sweet" to "female_sweet",
        "female_mature_royal" to "female_royal",
        "female_shrew" to "female_villain_ruthless",
        "female_lead_tender" to "female_lead_soft",
        "female_lead_affable" to "female_lead_lively",
        "female_grandma" to "female_grandma",
        "male_elder_hoarse" to "male_elder",
        "female_neutral_villain" to "female_villain_dominant",
    )

    /**
     * Legacy 32-hex Fish Audio voice IDs mapped to their legacy category, enabling zero-loss
     * deterministic migration of existing Room `books.narratorVoiceId` & `character_registry`.
     */
    private val LEGACY_FISH_HEX_TO_CATEGORY: Map<String, String> = mapOf(
        "59cb5986671546eaa6ca8ae6f29f6d22" to "narrator_male",
        "9b1d37d9e5074ee7b49840495e2fb2e3" to "male_lead_serious",
        "ecca6a81948244d4ad1f727aebbded7f" to "male_lead_warm",
        "e1492975c9364d24aab5fe63a38d3022" to "male_weak",
        "8ae19c06b5bc48968c4bf57bdeed5495" to "male_youth_18",
        "8adf850e94b548bc82f399524670d8c2" to "male_gentle_young",
        "3f62b49f697a4c0da3ee5cfd91d896b4" to "male_brother",
        "15896f78e288417db16cc34da8fc6f09" to "male_young_master",
        "949883a2776a4dfb9fd265080f50b93d" to "male_young_support",
        "b479a3fd424b4989b55a9a763b54da2b" to "male_middle",
        "a602ca0c05174d4aaed8182a0f0dc8ff" to "male_middle_accent",
        "881e3929b9914ae1ad72781fdb3d3121" to "male_feminine",
        "24aa8a3fca444287bd19ac4a70a10206" to "male_brother_17",
        "acd7c7cafa334bd0874df6118d036848" to "male_youth",
        "1daf1285298d4535b5a92c71e0a60a4a" to "male_villain",
        "c4af744ffc6645d79be983c1219ebb56" to "male_villain_young",
        "27959c9f76bc48d99f25ef9060c24614" to "male_villain_old",
        "30fcd408fe5742d29b045b8f6928d6d1" to "male_villain_monk",
        "d8456df652bb4dc6ba687120065d0be2" to "male_villain_extra1",
        "7a02aebcd8f94d8283a02842ce4ddd33" to "male_villain_extra2",
        "ef430a74cdea46818bdc772e785041ef" to "male_villain_extra3",
        "71673ece2fe14504ba77a856cfd0c35e" to "male_elder",
        "1a5e6f9daf3d46fab1f8ec76a41ad5fe" to "male_elder_2",
        "ba338f30499747298605a25eb18479c2" to "male_elder_3",
        "3f3c770b482e475faf8a6811e178f48a" to "male_emperor",
        "c2f4acddd5e343e3acba3d434355b8e2" to "male_general",
        "9a57d4b15e80433da1191abd881ed6ea" to "female_lead_gentle",
        "03397b4c4be74759b72533b663fbd001" to "female_lead_gentle",
        "99b1babeaf7c4f55950eb2c753f78b07" to "female_young",
        "23e171c3bbaa4642badf9c98ca31835c" to "female_playful",
        "8a88ef7d77d748e59879d8994e216e01" to "female_mature",
        "b2e7d827cc8249919463a5f72b98924f" to "female_elder",
        "a8031b6bcf9f424abd98d26b6fbaea55" to "female_child_1",
        "f82e3885ac22468eb6c773b96f2c5752" to "female_child_2",
        "fa9b1d1006404d01981abb22616af0b5" to "male_narr_doc",
        "f72fef8939f54fe8b8b64f312db5e17a" to "male_elder_storyteller",
        "8545f2bbf2634b05b9296626e8cb5fe1" to "male_narr_doc2",
        "c44c45fce45443aaa40b7721c01c7c86" to "male_support_doc",
        "10f122007e5540a585fcfdfbcdf11757" to "male_young_reader",
        "213197c413fa4f158ca451b093914428" to "female_radio_host",
        "27d841c7fdc449d88a89fbf46b55a28d" to "female_elegant",
        "d4e76e94763342bea69341524a547ef8" to "female_narr_warm",
        "4d8532199a3340f9bf0880bf20afc96a" to "male_lead_steady",
        "5c353fdb312f4888836a9a5680099ef0" to "male_lead_steady",
        "d6a375a1dbe1477790a4e750a7bd4d21" to "male_support_steady",
        "56a008a4346946f1a4a2301b23ae9970" to "female_lead_soft",
        "bdc493bc80cf4814bdb6080377bfa940" to "female_big_sister",
        "c4654abc438d4821a2c60be83923e4fb" to "male_news_anchor",
        "530a14adc5bf4189a86ca6af52e234b5" to "male_lead_soft",
        "1faf4a0bcc08449d8f2057464b1eab12" to "male_magnetic",
        "136f8d4e0d9f4de3b9a100533bf893c6" to "male_passersby",
        "fb83b809cbae45acaf0d78e71fc7ab09" to "male_minor_middle",
        "cf7666df6d354b0cb98ece686844da1b" to "male_child_playful",
        "9c7f73f9a94945dfb21e33d43071e2e4" to "male_villain_lead",
        "5b329a6724d446f58ce3d075f3da7d9c" to "male_villain_extra4",
        "22db8a83d25e453a9eeb417adf21e930" to "female_passersby",
        "b5ef4ddc1b9a49e6a4cdbbf8790a3f53" to "female_lively",
        "510d7514d3f945e3a645706f50d84e8d" to "female_sweet",
        "292a9d246d4244de8071756db525cf48" to "female_mature_royal",
        "51f8fa0e0c424d0088f3dc70211a45d5" to "female_shrew",
        "03506746f08644449b9ea9c78f7faea1" to "female_lead_tender",
        "32153ca8aff04850bf01a6fcd861c48c" to "female_lead_affable",
        "4e6f0a72b36e447084e454cdb6d75c36" to "female_grandma",
        "abc97a84007f4cddb522fe1ab1c0a76f" to "male_elder_hoarse",
        "8db9a5abab1f40b1a4e39a72f06fa5c5" to "female_neutral_villain",
    )

    private val QWEN_VOICE_ID_REGEX = Regex("^(?:qwen-audio-3\\.0-tts-(?:flash|plus)-[a-z0-9_]+|long[a-z0-9_.]+|loong[a-z0-9_.]+)$", RegexOption.IGNORE_CASE)
    private val FISH_HEX_ID_REGEX = Regex("^[0-9a-fA-F]{32}$")

    @Volatile
    private var activePackRef: SondyVoicePack? = null

    fun setActivePack(pack: SondyVoicePack?) {
        activePackRef = pack
    }

    fun getActivePack(): SondyVoicePack? = activePackRef

    fun activeSpecs(): List<VoiceCategorySpec> {
        val pack = activePackRef ?: return ALL
        return pack.voices.map { it.toCategorySpec() }.ifEmpty { ALL }
    }

    fun activeByCategory(): Map<String, VoiceCategorySpec> =
        activeSpecs().associateBy { it.category }

    fun activeByVoiceId(): Map<String, VoiceCategorySpec> =
        activeSpecs().associateBy { it.voiceId }

    fun isValidCategory(category: String?): Boolean {
        if (category == null) return false
        val pack = activePackRef
        if (pack != null && pack.voices.any { it.category == category || it.id == category }) return true
        return BY_CATEGORY.containsKey(category) || LEGACY_CATEGORY_MAP.containsKey(category)
    }

    fun canonicalCategory(category: String?): String? {
        val raw = category?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val pack = activePackRef
        if (pack != null) {
            pack.voices.firstOrNull { it.category == raw || it.id == raw }?.let { return it.category.ifBlank { it.id } }
        }
        if (BY_CATEGORY.containsKey(raw)) return raw
        return LEGACY_CATEGORY_MAP[raw]
    }

    fun voiceIdFor(category: String): String {
        val canonical = canonicalCategory(category)
            ?: throw IllegalArgumentException("Unknown voice category: $category")
        val pack = activePackRef
        if (pack != null) {
            pack.voices.firstOrNull { it.category == canonical || it.id == canonical }?.let { return it.providerVoiceId }
        }
        return BY_CATEGORY[canonical]?.voiceId
            ?: activeSpecs().firstOrNull()?.voiceId
            ?: NARRATOR_VOICE_ID
    }

    fun speedFor(category: String): Float? {
        val canonical = canonicalCategory(category) ?: return null
        val pack = activePackRef
        if (pack != null) {
            pack.voices.firstOrNull { it.category == canonical || it.id == canonical }?.let { return it.params.speed }
        }
        return BY_CATEGORY[canonical]?.speed
    }

    /**
     * Normalizes any stored voice identifier — active Voice Pack entry, Qwen voice ID,
     * current or legacy category key, or legacy 32-hex Fish Audio ID —
     * into a valid provider voice parameter.
     */
    fun resolveQwenVoiceId(
        raw: String?,
        fallback: String = NARRATOR_VOICE_ID,
        hintCategory: String? = null,
    ): String {
        val trimmed = raw?.trim().orEmpty()
        val pack = activePackRef
        if (trimmed.isNotEmpty()) {
            if (pack != null) {
                pack.voices.firstOrNull { it.providerVoiceId == trimmed }?.let { return it.providerVoiceId }
                pack.voices.firstOrNull { it.id == trimmed || it.category == trimmed }?.let { return it.providerVoiceId }
                // For non-Qwen packs (e.g. OpenAI / Fish / Custom), preserve explicit custom voice IDs
                if (SondyVoicePack.normalizeProvider(pack.provider) != "qwen") {
                    return trimmed
                }
            }
            BY_VOICE_ID[trimmed]?.let { return it.voiceId }
            if (QWEN_VOICE_ID_REGEX.matches(trimmed)) return trimmed
            canonicalCategory(trimmed)?.let { return voiceIdFor(it) }
            val stripped = trimmed
                .removePrefix("voi_qw_")
                .removePrefix("voi_sf_")
                .removePrefix("sf_")
            canonicalCategory(stripped)?.let { return voiceIdFor(it) }
            if (FISH_HEX_ID_REGEX.matches(trimmed)) {
                LEGACY_FISH_HEX_TO_CATEGORY[trimmed.lowercase()]?.let { legacyCat ->
                    canonicalCategory(legacyCat)?.let { return voiceIdFor(it) }
                }
            }
        }
        canonicalCategory(hintCategory)?.let { return voiceIdFor(it) }
        if (pack != null && SondyVoicePack.normalizeProvider(pack.provider) != "qwen") {
            return pack.defaultNarrator()?.providerVoiceId ?: fallback
        }
        return fallback
    }

    /**
     * Backward-compatible alias used by any caller migrating from Fish Audio.
     */
    fun resolveFishVoiceId(raw: String?, fallback: String = NARRATOR_VOICE_ID): String =
        resolveQwenVoiceId(raw, fallback)

    /**
     * 6-way deterministic fallback mapping when LLM omits or outputs an unknown voice category.
     */
    fun fallbackCategory(gender: String?, importance: String?): String {
        val g = (gender ?: "unknown").trim().lowercase()
        val imp = (importance ?: "minor").trim().lowercase()
        val pack = activePackRef
        if (pack != null && pack.id != SondyVoicePack.BUILTIN_QWEN_ID) {
            val candidates = pack.autoCastVoices()
            val match = candidates.firstOrNull { it.gender == g && it.tier == imp }
                ?: candidates.firstOrNull { it.gender == g }
                ?: candidates.firstOrNull()
            if (match != null) return match.category.ifBlank { match.id }
        }
        return when {
            g == "female" && imp == "protagonist" -> "female_lead_gentle"
            g == "female" && imp == "supporting" -> "female_lively"
            g == "female" -> "female_passersby"
            imp == "protagonist" -> "male_lead_steady"
            imp == "supporting" -> "male_support_gentle"
            else -> "male_passersby"
        }
    }

    /**
     * Compact voice pool block injected into the sparse-annotation LLM prompt.
     * Uses the active Voice Pack when configured, excluding default narrator so characters
     * never collide with narrator voice.
     */
    fun poolForLlm(): String {
        val pack = activePackRef
        if (pack != null) {
            return pack.toLlmPoolPrompt()
        }
        return CHARACTER_CATEGORIES.joinToString("\n") { "${it.category}: ${it.label}" }
    }
}
