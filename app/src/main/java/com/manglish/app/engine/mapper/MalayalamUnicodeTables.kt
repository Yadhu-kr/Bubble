package com.manglish.app.engine.mapper

object MalayalamUnicodeTables {

    const val VIRAMA = "\u0D4D" // ്
    const val ANUSVARA = "\u0D02" // ം
    const val VISARGA = "\u0D03" // ഃ

    // Independent Vowels (Beginning of a word / syllable without preceding consonant)
    val INDEPENDENT_VOWELS = linkedMapOf(
        "aaa" to "\u0D06",
        "aa" to "\u0D06", // ആ
        "a" to "\u0D05",  // അ
        "A" to "\u0D06",  // ആ
        "eee" to "\u0D08",
        "ee" to "\u0D08", // ഈ
        "ii" to "\u0D08", // ഈ
        "i" to "\u0D07",  // ഇ
        "I" to "\u0D08",  // ഈ
        "ooo" to "\u0D0A",
        "oo" to "\u0D0A", // ഊ
        "uu" to "\u0D0A", // ഊ
        "u" to "\u0D09",  // ഉ
        "U" to "\u0D0A",  // ഊ
        "ai" to "\u0D10", // ഐ
        "ae" to "\u0D0F", // ഏ
        "ea" to "\u0D0F", // ഏ
        "ee" to "\u0D08", // ഈ
        "e" to "\u0D0E",  // എ
        "E" to "\u0D0F",  // ഏ
        "oa" to "\u0D13", // ഓ
        "ou" to "\u0D14", // ഔ
        "au" to "\u0D14", // ഔ
        "oi" to "\u0D12\u0D2F\u0D4D",
        "o" to "\u0D12",  // ഒ
        "O" to "\u0D13",  // ഓ
        "r" to "\u0D0B"   // ഋ
    )

    // Dependent Vowel Signs (Matras) following a consonant
    val VOWEL_SIGNS = linkedMapOf(
        "aaa" to "\u0D3E",
        "aa" to "\u0D3E", // ാ
        "a" to "",        // inherent vowel
        "A" to "\u0D3E",  // ാ
        "eee" to "\u0D40",
        "ee" to "\u0D40", // ീ
        "ii" to "\u0D40", // ീ
        "i" to "\u0D3F",  // ി
        "I" to "\u0D40",  // ീ
        "ooo" to "\u0D42",
        "oo" to "\u0D42", // ൂ
        "uu" to "\u0D42", // ൂ
        "u" to "\u0D41",  // ു
        "U" to "\u0D42",  // ൂ
        "ai" to "\u0D48", // ൈ
        "ae" to "\u0D47", // േ
        "ea" to "\u0D47", // േ
        "e" to "\u0D46",  // െ
        "E" to "\u0D47",  // േ
        "oa" to "\u0D4B", // ോ
        "ou" to "\u0D57", // ൗ
        "au" to "\u0D57", // ൗ
        "o" to "\u0D4A",  // ൊ
        "O" to "\u0D4B"   // ോ
    )

    // Chillu letters
    val CHILLU_MAP = mapOf(
        "n" to "\u0D7B", // ൻ
        "l" to "\u0D7D", // ൽ
        "r" to "\u0D7C", // ർ
        "L" to "\u0D7E", // ൾ
        "N" to "\u0D7A", // ൺ
        "k" to "\u0D7F"  // ൿ
    )

    // Compound Consonants & Conjuncts
    val CONJUNCTS = linkedMapOf(
        "nch" to "\u0D1E\u0D4D\u0D1A", // ഞ്ച
        "nj" to "\u0D1E\u0D4D\u0D1E",  // ഞ്ഞ
        "ng" to "\u0D19\u0D4D\u0D19",  // ങ്ങ
        "nk" to "\u0D19\u0D4D\u0D15",  // ങ്ക
        "kk" to "\u0D15\u0D4D\u0D15",  // ക്ക
        "cch" to "\u0D1A\u0D4D\u0D1A", // ച്ച
        "ch" to "\u0D1A",              // ച
        "jj" to "\u0D1C\u0D4D\u0D1C",  // ജ്ജ
        "tt" to "\u0D1F\u0D4D\u0D1F",  // ട്ട
        "dd" to "\u0D21\u0D4D\u0D21",  // ഡ്ഡ
        "nth" to "\u0D28\u0D4D\u0D24", // ന്ത
        "nthh" to "\u0D28\u0D4D\u0D25",// ന്ഥ
        "ndh" to "\u0D28\u0D4D\u0D27", // ന്ധ
        "nd" to "\u0D23\u0D4D\u0D21",  // ണ്ട
        "nt" to "\u0D28\u0D4D\u0D31",  // ന്റ
        "nn" to "\u0D28\u0D4D\u0D28",  // ന്ന
        "NN" to "\u0D23\u0D4D\u0D23",  // ണ്ണ
        "thh" to "\u0D25",             // ഥ
        "th" to "\u0D24",              // ത
        "tth" to "\u0D24\u0D4D\u0D24", // ത്ത
        "dh" to "\u0D26",              // ദ
        "dhh" to "\u0D27",             // ധ
        "pp" to "\u0D2A\u0D4D\u0D2A",  // പ്പ
        "bb" to "\u0D2C\u0D4D\u0D2C",  // ബ്ബ
        "mp" to "\u0D2E\u0D4D\u0D2A",  // മ്പ
        "mb" to "\u0D2E\u0D4D\u0D2C",  // മ്പ
        "mm" to "\u0D2E\u0D4D\u0D2E",  // മ്മ
        "yy" to "\u0D2F\u0D4D\u0D2F",  // യ്യ
        "ll" to "\u0D32\u0D4D\u0D32",  // ല്ല
        "LL" to "\u0D33\u0D4D\u0D33",  // ള്ള
        "vv" to "\u0D35\u0D4D\u0D35",  // വ്വ
        "ww" to "\u0D35\u0D4D\u0D35",  // വ്വ
        "zh" to "\u0D34",              // ഴ
        "shh" to "\u0D37",             // ഷ
        "sh" to "\u0D36",              // ശ
        "ss" to "\u0D38\u0D4D\u0D38",  // സ്സ
        "rr" to "\u0D31\u0D4D\u0D31",  // റ്റ
        "kh" to "\u0D16",              // ഖ
        "gh" to "\u0D18",              // ഘ
        "jh" to "\u0D1D",              // ഝ
        "ph" to "\u0D2B",              // ഫ
        "bh" to "\u0D2D",              // ഭ
        "k" to "\u0D15",               // ക
        "g" to "\u0D17",               // ഗ
        "j" to "\u0D1C",               // ജ
        "T" to "\u0D1F",               // ട
        "D" to "\u0D21",               // ഡ
        "N" to "\u0D23",               // ണ
        "t" to "\u0D24",               // ത
        "d" to "\u0D26",               // ദ
        "n" to "\u0D28",               // ന
        "p" to "\u0D2A",               // പ
        "f" to "\u0D2B",               // ഫ
        "b" to "\u0D2C",               // ബ
        "m" to "\u0D2E",               // മ
        "y" to "\u0D2F",               // യ
        "r" to "\u0D30",               // ര
        "l" to "\u0D32",               // ല
        "v" to "\u0D35",               // വ
        "w" to "\u0D35",               // വ
        "s" to "\u0D38",               // സ
        "h" to "\u0D39",               // ഹ
        "L" to "\u0D33",               // ള
        "R" to "\u0D31",               // റ
        "x" to "\u0D15\u0D4D\u0D38",   // ക്സ
        "z" to "\u0D38"                // സ
    )

    // Comprehensive Conversational Roots & Chat Lexicon (200+ entries)
    val COMMON_CHAT_WORDS = mapOf(
        // Pronouns & Demonstratives
        "njan" to "ഞാൻ", "njaan" to "ഞാൻ", "njanum" to "ഞാനും", "ente" to "എന്റെ", "enikku" to "എനിക്ക്", "enikk" to "എനിക്ക്", "ennodu" to "എന്നോട്", "enne" to "എന്നെ",
        "nee" to "നീ", "ninakku" to "നിനക്ക്", "ninakk" to "നിനക്ക്", "ninte" to "നിന്റെ", "ninne" to "നിന്നെ", "ninnodu" to "നിന്നോട്",
        "nammal" to "നമ്മൾ", "nammude" to "നമ്മുടെ", "namukku" to "നമുക്ക്", "namukk" to "നമുക്ക്",
        "ningal" to "നിങ്ങൾ", "ningalude" to "നിങ്ങളുടെ", "ningalkku" to "നിങ്ങൾക്ക്", "ningalkk" to "നിങ്ങൾക്ക്",
        "avan" to "അവൻ", "avante" to "അവന്റെ", "avannu" to "അവന്", "avane" to "അവനെ", "avanodu" to "അവനോട്",
        "aval" to "അവൾ", "avalude" to "അവളുടെ", "avalkku" to "അവൾക്ക്", "avale" to "അവളെ", "avalodu" to "അവളോട്",
        "avar" to "അവർ", "avarude" to "അവരുടെ", "avarkku" to "അവർക്ക്",
        "ithu" to "ഇത്", "athu" to "അത്", "ethu" to "ഏത്", "ithokke" to "ഇതൊക്കെ", "athokke" to "അതൊക്കെ",
        "ivide" to "ഇവിടെ", "avide" to "അവിടെ", "evide" to "എവിടെ", "engane" to "എങ്ങനെ", "ingane" to "ഇങ്ങനെ", "angane" to "അങ്ങനെ",
        
        // Question Words & Particles
        "enth" to "എന്ത്", "entha" to "എന്താ", "enthanu" to "എന്താണ്", "entharu" to "എന്താടാ", "enthoke" to "എന്തൊക്കെ", "enthokke" to "എന്തൊക്കെ",
        "enthokkeyund" to "എന്തൊക്കെയാണ്", "enthokkeyundu" to "എന്തൊക്കെയാണ്",
        "eppol" to "എപ്പോൾ", "ippol" to "ഇപ്പോൾ", "appol" to "അപ്പോൾ", "eppozhum" to "എപ്പോഴും",
        "aaru" to "ആര്", "aarokke" to "ആരൊക്കെ", "aaro" to "ആരോ",
        "aano" to "ആണോ", "ano" to "ആണോ", "aanu" to "ആണ്", "anu" to "ആണ്", "aan" to "ആണ്", "aane" to "ആണ്",
        "undo" to "ഉണ്ടോ", "undu" to "ഉണ്ട്", "und" to "ഉണ്ട്",
        "illa" to "ഇല്ല", "illallo" to "ഇല്ലല്ലോ", "illathe" to "ഇല്ലാതെ",
        "alle" to "അല്ലേ", "alla" to "അല്ല", "allallo" to "അല്ലല്ലോ", "allathe" to "അല്ലാതെ",
        "athe" to "അതെ", "aamen" to "ആമേൻ",

        // Common Conversational Verbs & Roots
        "vannu" to "വന്നു", "varum" to "വരും", "varunnu" to "വരുന്നു", "varatte" to "വരട്ടെ", "vaa" to "വാ", "varoo" to "വരൂ",
        "poyi" to "പോയി", "povam" to "പോവാം", "pokunnu" to "പോകുന്നു", "pottte" to "പോട്ടെ", "poko" to "പോക്കോ",
        "cheythu" to "ചെയ്തു", "cheyyam" to "ചെയ്യാം", "cheyyunnu" to "ചെയ്യുന്നു", "cheyyo" to "ചെയ്യോ",
        "kandu" to "കണ്ടു", "kaanam" to "കാണാം", "kaanunnu" to "കാണുന്നു", "kando" to "കണ്ടോ", "kandille" to "കണ്ടില്ലേ",
        "paranju" to "പറഞ്ഞു", "parayam" to "പറയാം", "parayunnu" to "പറയുന്നു", "parayu" to "പറയൂ",
        "kelkku" to "കേൾക്കൂ", "kettu" to "കേട്ടു", "kelkkam" to "കേൾക്കാം",
        "thannu" to "തന്നു", "tharam" to "തരാം", "tharoo" to "തരൂ", "tha" to "താ",
        "nokkam" to "നോക്കാം", "nokku" to "നോക്കൂ", "nokki" to "നോക്കി",
        "ariyo" to "അറിയോ", "ariyaam" to "അറിയാം", "ariyam" to "അറിയാം", "ariyilla" to "അറിയില്ല", "ariyille" to "അറിയില്ലേ",
        "kazhinju" to "കഴിഞ്ഞു", "kazhiyo" to "കഴിയോ", "kazhiyam" to "കഴിയാം",
        "vangi" to "വാങ്ങി", "vangam" to "വാങ്ങാം",
        "irunnu" to "ഇരുന്നു", "irikku" to "ഇരിക്കൂ", "irikkam" to "ഇരിക്കാം",

        // Time, Adjectives, Adverbs & Connectors
        "sugham" to "സുഖം", "sukham" to "സുഖം", "sughamaano" to "സുഖമാണോ", "sukhamaano" to "സുഖമാണോ", "sughamalle" to "സുഖമല്ലേ",
        "vishesham" to "വിശേഷം", "visheshangal" to "വിശേഷങ്ങൾ",
        "innu" to "ഇന്ന്", "naale" to "നാളെ", "innale" to "ഇന്നലെ",
        "neram" to "നേരം", "samayam" to "സമയം", "raathri" to "രാത്രി", "ravile" to "രാവിലെ", "vaikitt" to "വൈകിട്ട്",
        "nalla" to "നല്ല", "valare" to "വളരെ", "kurae" to "കുറെ", "kurachu" to "കുറച്ച്", "kooduthal" to "കൂടുതൽ",
        "oru" to "ഒരു", "onnum" to "ഒന്നും", "ellam" to "എല്ലാം", "ellarum" to "എല്ലാവരും",
        "athukondu" to "അതുകൊണ്ട്", "athukond" to "അതുകൊണ്ട്", "athinu" to "അതിന്", "ithinu" to "ഇതിന്",
        "veettil" to "വീട്ടിൽ", "veedu" to "വീട്", "nattil" to "നാട്ടിൽ", "naadu" to "നാട്",
        "sneham" to "സ്നേഹം", "snehatthode" to "സ്നേഹത്തോടെ", "santhosham" to "സന്തോഷം",
        "shari" to "ശരി", "sheriyaanu" to "ശരിയാണ്", "sheriyo" to "ശരിയോ",

        // Slang & Youth Culture Chat Words
        "machane" to "മച്ചാനെ", "bro" to "bro", "bhai" to "ഭായ്", "chunk" to "ചങ്ക്", "chunkzz" to "ചങ്ക്സ്",
        "adipoli" to "അടിപൊളി", "adipolii" to "അടിപൊളി", "pwoli" to "പൊളി", "poli" to "പൊളി", "polichu" to "പൊളിച്ചു", "polikku" to "പൊളിക്കൂ",
        "kidu" to "കിടു", "kidilan" to "കിടിലൻ", "thakarthu" to "തകർത്തു", "scene" to "scene", "uyir" to "ഉയിർ", "mass" to "മാസ്സ്",
        "pinnallathe" to "പിന്നല്ലാതെ", "pinne" to "പിന്നെ", "chetta" to "ചേട്ടാ", "chechi" to "ചേച്ചീ", "aliyan" to "അളിയാ"
    )
}
