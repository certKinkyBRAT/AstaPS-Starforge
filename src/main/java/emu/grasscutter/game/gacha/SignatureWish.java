package emu.grasscutter.game.gacha;

/** A derived schedule per character prevents a delayed pull from buying a different lineup. */
record SignatureWish(int weapon, String preview, int... companions) {
    static final int SOURCE = 6666;
    private static final int BASE = 20000;

    static int schedule(int card) {
        return BASE + card;
    }

    // First listed five-star in the build guide. Zhongli and Mona have no ranked five-star.
    static SignatureWish forCard(int card) {
        return switch (card) {
            case 1002 -> new SignatureWish(11509, "A165", 11425, 11424, 11414, 11401, 11432); // Kamisato Ayaka — Mistsplitter Reforged
            case 1003 -> new SignatureWish(11505, "A034", 11417, 11401, 11414, 11403, 11425); // Jean — Primordial Jade Cutter
            case 1016 -> new SignatureWish(12511, "A123", 12406, 12409, 12405, 12412, 12436); // Diluc — Beacon of the Reed Sea
            case 1022 -> new SignatureWish(15515, "A267", 15402, 15401, 15410, 15416, 15413); // Venti — The Daybreak Chronicles
            case 1026 -> new SignatureWish(13505, "A174", 13404, 13405, 13406, 13407, 13427); // Xiao — Primordial Jade Winged-Spear
            case 1029 -> new SignatureWish(14521, "A288", 14402, 14425, 14434, 14435, 14407); // Klee — Reliquary of Truth
            case 1030 -> new SignatureWish(13504, "A264", 13407, 13426, 13402, 13425, 13415); // Zhongli — Vortex Vanquisher
            case 1033 -> new SignatureWish(15507, "A150", 15406, 15409, 15405, 15402, 15416); // Tartaglia — Polar Star
            case 1035 -> new SignatureWish(11503, "A201", 11401, 11425, 11432, 11417, 11436); // Qiqi — Freedom-Sworn
            case 1037 -> new SignatureWish(15512, "A213", 15406, 15414, 15430, 15427, 15409); // Ganyu — The First Great Magic
            case 1038 -> new SignatureWish(11514, "A207", 11431, 11415, 11401, 11414, 11424); // Albedo — Uraku Misugiri
            case 1041 -> new SignatureWish(14501, "A047", 14401, 14406, 14427, 14403, 14416); // Mona — Skyward Atlas
            case 1042 -> new SignatureWish(11509, "A165", 11425, 11405, 11409, 11432, 11401); // Keqing — Mistsplitter Reforged
            case 1046 -> new SignatureWish(13501, "A210", 13405, 13401, 13424, 13406, 13404); // Hu Tao — Staff of Homa
            case 1047 -> new SignatureWish(11503, "A201", 11418, 11407, 11401, 11422, 11436); // Kaedehara Kazuha — Freedom-Sworn
            case 1049 -> new SignatureWish(15509, "A168", 15405, 15414, 15406, 15425, 15431); // Yoimiya — Thundering Pulse
            case 1051 -> new SignatureWish(12511, "A123", 12412, 12406, 12409, 12425, 12401); // Eula — Beacon of the Reed Sea
            case 1052 -> new SignatureWish(13509, "A168", 13415, 13416, 13405, 13407, 13406); // Raiden Shogun — Engulfing Lightning
            case 1054 -> new SignatureWish(14506, "A144", 14406, 14427, 14414, 14401, 14424); // Sangonomiya Kokomi — Everlasting Moonglow
            case 1057 -> new SignatureWish(12510, "A177", 12409, 12407, 12408, 12425, 12406); // Arataki Itto — Redhorn Stonethresher
            case 1058 -> new SignatureWish(14509, "A174", 14436, 14435, 14416, 14402, 14434); // Yae Miko — Kagura's Verity
            case 1060 -> new SignatureWish(15508, "A258", 15401, 15403, 15416, 15402, 15411); // Yelan — Aqua Simulacra
            case 1062 -> new SignatureWish(15507, "A150", 15403, 15406, 15425, 15414, 15401); // Aloy — Polar Star
            case 1063 -> new SignatureWish(13507, "A243", 13407, 13432, 13405, 13417, 13415); // Shenhe — Calamity Queller
            case 1066 -> new SignatureWish(11510, "A162", 11425, 11409, 11432, 11401, 11426); // Kamisato Ayato — Haran Geppaku Futsu
            case 1069 -> new SignatureWish(15511, "A093", 15406, 15409, 15414, 15402, 15430); // Tighnari — Hunter's Path
            case 1070 -> new SignatureWish(11511, "A195", 11427, 11417, 11433, 11401, 11403); // Nilou — Key of Khaj-Nisut
            case 1071 -> new SignatureWish(13511, "A162", 13405, 13434, 13432, 13404, 13424); // Cyno — Staff of the Scarlet Sands
            case 1073 -> new SignatureWish(14511, "A210", 14407, 14416, 14434, 14403, 14402); // Nahida — A Thousand Floating Dreams
            case 1075 -> new SignatureWish(14512, "A186", 14425, 14402, 14405, 14408, 14413); // Wanderer — Tulaytullah's Remembrance
            case 1078 -> new SignatureWish(11512, "A189", 11407, 11424, 11422, 11409, 11418); // Alhaitham — Light of Foliar Incision
            case 1079 -> new SignatureWish(12511, "A123", 12403, 12433, 12401, 12415, 12425); // Dehya — Beacon of the Reed Sea
            case 1082 -> new SignatureWish(14505, "A186", 14401, 14406, 14430, 14403, 14432); // Baizhu — Jadefall's Splendor
            case 1084 -> new SignatureWish(15512, "A213", 15406, 15425, 15431, 15435, 15414); // Lyney — The First Great Magic
            case 1086 -> new SignatureWish(14513, "A228", 14435, 14436, 14402, 14416, 14434); // Wriothesley — Cashflow Supervision
            case 1087 -> new SignatureWish(14514, "A276", 14424, 14427, 14406, 14408, 14401); // Neuvillette — Tome of the Eternal Flow
            case 1089 -> new SignatureWish(11513, "A261", 11401, 11433, 11413, 11426, 11427); // Furina — Splendor of Tranquil Waters
            case 1091 -> new SignatureWish(12514, "A294", 12425, 12409, 12426, 12406, 12410); // Navia — A Thousand Blazing Suns
            case 1093 -> new SignatureWish(14515, "A231", 14401, 14415, 14425, 14414, 14406); // Xianyun — Crane's Echoing Call
            case 1094 -> new SignatureWish(11514, "A207", 11431, 11415, 11401, 11414, 11425); // Chiori — Uraku Misugiri
            case 1095 -> new SignatureWish(15513, "A225", 15401, 15403, 15437, 15418, 15411); // Sigewinne — Silvershower Heartstrings
            case 1096 -> new SignatureWish(13511, "A162", 13405, 13424, 13419, 13434, 13401); // Arlecchino — Staff of the Scarlet Sands
            case 1098 -> new SignatureWish(11515, "A222", 11425, 11409, 11432, 11405, 11401); // Clorinde — Absolution
            case 1099 -> new SignatureWish(13513, "A246", 13405, 13419, 13404, 13415, 13407); // Emilie — Lumidouce Elegy
            case 4101 -> new SignatureWish(12513, "A240", 12409, 12431, 12425, 12436, 12406); // Kinich — Fang of the Mountain King
            case 4102 -> new SignatureWish(14516, "A252", 14431, 14402, 14424, 14406, 14401); // Mualani — Surf's Up
            case 4103 -> new SignatureWish(11516, "A270", 11401, 11431, 11415, 11403, 11426); // Xilonen — Peak Patrol Song
            case 4104 -> new SignatureWish(15514, "A285", 15431, 15430, 15414, 15425, 15406); // Chasca — Astral Vulture's Crimson Plumage
            case 4106 -> new SignatureWish(12514, "A294", 12409, 12425, 12406, 12436, 12405); // Mavuika — A Thousand Blazing Suns
            case 4107 -> new SignatureWish(14517, "A219", 14401, 14416, 14403, 14432, 14434); // Citlali — Starcaller's Watch
            case 4109 -> new SignatureWish(14518, "A225", 14403, 14402, 14434, 14416, 14407); // Yumemizuki Mizuki — Sunny Morning Sleep-In
            case 4111 -> new SignatureWish(14519, "A270", 14402, 14435, 14437, 14425, 14436); // Varesa — Vivid Notions
            case 4112 -> new SignatureWish(13514, "A282", 13407, 13405, 13415, 13424, 13404); // Escoffier — Symphonist of Scents
            case 4114 -> new SignatureWish(11517, "A282", 11432, 11425, 11409, 11408, 11430); // Skirk — Azurelight
            case 4116 -> new SignatureWish(13515, "A273", 13405, 13424, 13433, 13434, 13407); // Ineffa — Fractured Halo
            case 4119 -> new SignatureWish(14520, "A288", 14432, 14401, 14403, 14416, 14406); // Lauma — Nightweaver's Looking Glass
            case 4120 -> new SignatureWish(13516, "A279", 13405, 13424, 13434, 13433, 13432); // Flins — Bloodsoaked Ruins
            case 4122 -> new SignatureWish(14521, "A288", 14434, 14402, 14424, 14433, 14403); // Nefer — Reliquary of Truth
            case 4123 -> new SignatureWish(11518, "A291", 11424, 11401, 11425, 11405, 11437); // Durin — Athame Artis
            case 4125 -> new SignatureWish(14522, "A273", 14424, 14401, 14406, 14430, 14403); // Columbina — Nocturne's Curtain Call
            case 4126 -> new SignatureWish(11519, "A276", 11431, 11415, 11401, 11425, 11424); // Zibai — Lightbearing Moonshard
            case 4128 -> new SignatureWish(12515, "A279", 12409, 12436, 12424, 12425, 12408); // Varka — Gest of the Mighty Wolf
            case 4129 -> new SignatureWish(13517, "A294", 13405, 13424, 13404, 13434, 13427); // Lohen — Disaster and Remorse
            case 4130 -> new SignatureWish(15516, "A285", 15433, 15401, 15418, 15403, 15426); // Linnea — Golden Frostbound Oath
            case 4131 -> new SignatureWish(14523, "A291", 14415, 14401, 14425, 14402, 14414); // Nicole — Angelos' Heptades
            case 4133 -> new SignatureWish(12516, "A297", 12436, 12435, 12418, 12425, 12408); // Sandrone — A Teaspoon of Transcendence
            case 4150 -> new SignatureWish(11520, "A303", 11425, 11436, 11435, 11401, 11424); // Odette — Whitelake Frostfeather
            case 4140 -> new SignatureWish(14524, "A309", 14406, 14430, 14424, 14401, 14431); // Vodyanitsa — Hymn of the Maelstrom
            case 4143 -> new SignatureWish(11522, "A309", 11437, 11436, 11425, 11435, 11438); // Vesna — Beyond the Chrysalis
            case 4136 -> new SignatureWish(14525, "A315", 14434, 14416, 14437, 14435, 14432); // Mitya — Starsealed Edict
            case 4149 -> new SignatureWish(15517, "A020", 15435, 15437, 15408, 15413, 15425); // Anastasya — Silverdawn
            case 4147 -> new SignatureWish(12517, "A020", 12438, 12401, 12426, 12436, 12409); // Danica — Torrents of Spring
            default -> null;
        };
    }
}
