package com.studynotes.app.pdf.template

/** The colour keywords templates may write, and hex. A colour the app does not know reads as ink. */
internal object TemplateColours {

    private val names: Map<String, Int> = HashMap<String, Int>(192).apply {
        fun add(name: String, hex: Int) {
            this[name] = 0xFF000000.toInt() or hex
        }
        add("black", 0x000000); add("white", 0xFFFFFF); add("red", 0xFF0000); add("lime", 0x00FF00)
        add("blue", 0x0000FF); add("yellow", 0xFFFF00); add("cyan", 0x00FFFF); add("aqua", 0x00FFFF)
        add("magenta", 0xFF00FF); add("fuchsia", 0xFF00FF); add("silver", 0xC0C0C0); add("gray", 0x808080)
        add("grey", 0x808080); add("maroon", 0x800000); add("olive", 0x808000); add("green", 0x008000)
        add("purple", 0x800080); add("teal", 0x008080); add("navy", 0x000080); add("orange", 0xFFA500)
        add("pink", 0xFFC0CB); add("brown", 0xA52A2A); add("gold", 0xFFD700); add("indigo", 0x4B0082)
        add("violet", 0xEE82EE); add("beige", 0xF5F5DC); add("ivory", 0xFFFFF0); add("khaki", 0xF0E68C)
        add("coral", 0xFF7F50); add("salmon", 0xFA8072); add("crimson", 0xDC143C); add("tomato", 0xFF6347)
        add("orchid", 0xDA70D6); add("plum", 0xDDA0DD); add("tan", 0xD2B48C); add("linen", 0xFAF0E6)
        add("snow", 0xFFFAFA); add("azure", 0xF0FFFF); add("seashell", 0xFFF5EE); add("wheat", 0xF5DEB3)
        add("steelblue", 0x4682B4); add("royalblue", 0x4169E1); add("skyblue", 0x87CEEB)
        add("lightblue", 0xADD8E6); add("darkblue", 0x00008B); add("midnightblue", 0x191970)
        add("cadetblue", 0x5F9EA0); add("cornflowerblue", 0x6495ED); add("dodgerblue", 0x1E90FF)
        add("deepskyblue", 0x00BFFF); add("powderblue", 0xB0E0E6); add("slateblue", 0x6A5ACD)
        add("slategray", 0x708090); add("slategrey", 0x708090); add("lightsteelblue", 0xB0C4DE)
        add("lightgray", 0xD3D3D3); add("lightgrey", 0xD3D3D3); add("darkgray", 0xA9A9A9)
        add("darkgrey", 0xA9A9A9); add("dimgray", 0x696969); add("dimgrey", 0x696969)
        add("gainsboro", 0xDCDCDC); add("whitesmoke", 0xF5F5F5); add("ghostwhite", 0xF8F8FF)
        add("aliceblue", 0xF0F8FF); add("honeydew", 0xF0FFF0); add("mintcream", 0xF5FFFA)
        add("lavender", 0xE6E6FA); add("thistle", 0xD8BFD8); add("mistyrose", 0xFFE4E1)
        add("lavenderblush", 0xFFF0F5); add("oldlace", 0xFDF5E6); add("antiquewhite", 0xFAEBD7)
        add("blanchedalmond", 0xFFEBCD); add("bisque", 0xFFE4C4); add("peachpuff", 0xFFDAB9)
        add("navajowhite", 0xFFDEAD); add("moccasin", 0xFFE4B5); add("papayawhip", 0xFFEFD5)
        add("cornsilk", 0xFFF8DC); add("lemonchiffon", 0xFFFACD); add("lightyellow", 0xFFFFE0)
        add("lightgoldenrodyellow", 0xFAFAD2); add("palegoldenrod", 0xEEE8AA)
        add("darkkhaki", 0xBDB76B); add("greenyellow", 0xADFF2F); add("chartreuse", 0x7FFF00)
        add("lawngreen", 0x7CFC00); add("limegreen", 0x32CD32); add("forestgreen", 0x228B22)
        add("darkgreen", 0x006400); add("seagreen", 0x2E8B57); add("mediumseagreen", 0x3CB371)
        add("springgreen", 0x00FF7F); add("mediumspringgreen", 0x00FA9A); add("lightgreen", 0x90EE90)
        add("palegreen", 0x98FB98); add("darkolivegreen", 0x556B2F); add("olivedrab", 0x6B8E23)
        add("yellowgreen", 0x9ACD32); add("darkseagreen", 0x8FBC8F); add("aquamarine", 0x7FFFD4)
        add("turquoise", 0x40E0D0); add("mediumturquoise", 0x48D1CC); add("darkturquoise", 0x00CED1)
        add("paleturquoise", 0xAFEEEE); add("lightcyan", 0xE0FFFF); add("lightseagreen", 0x20B2AA)
        add("mediumaquamarine", 0x66CDAA); add("darkcyan", 0x008B8B); add("cadetblue", 0x5F9EA0)
        add("darkslateblue", 0x483D8B); add("mediumslateblue", 0x7B68EE); add("mediumpurple", 0x9370DB)
        add("rebeccapurple", 0x663399); add("blueviolet", 0x8A2BE2); add("darkorchid", 0x9932CC)
        add("darkviolet", 0x9400D3); add("darkmagenta", 0x8B008B); add("mediumorchid", 0xBA55D3)
        add("mediumvioletred", 0xC71585); add("palevioletred", 0xDB7093); add("deeppink", 0xFF1493)
        add("hotpink", 0xFF69B4); add("lightpink", 0xFFB6C1); add("rosybrown", 0xBC8F8F)
        add("indianred", 0xCD5C5C); add("firebrick", 0xB22222); add("darkred", 0x8B0000)
        add("sienna", 0xA0522D); add("saddlebrown", 0x8B4513); add("peru", 0xCD853F)
        add("chocolate", 0xD2691E); add("darkorange", 0xFF8C00); add("darkgoldenrod", 0xB8860B)
        add("goldenrod", 0xDAA520); add("burlywood", 0xDEB887); add("sandybrown", 0xF4A460)
        add("lightsalmon", 0xFFA07A); add("darksalmon", 0xE9967A); add("lightcoral", 0xF08080)
    }

    fun byName(name: String): Int? = names[name.lowercase()]

    /** `#rgb`, `#rgba`, `#rrggbb` or `#rrggbbaa`; null when it is not one. */
    fun byHex(text: String): Int? {
        if (text.length < 4 || text[0] != '#') return null
        val h = text.substring(1)
        fun pair(i: Int) = h.substring(i, i + 2).toInt(16)
        fun one(i: Int) = h.substring(i, i + 1).toInt(16) * 17
        return try {
            when (h.length) {
                3 -> 0xFF000000.toInt() or (one(0) shl 16) or (one(1) shl 8) or one(2)
                4 -> (one(3) shl 24) or (one(0) shl 16) or (one(1) shl 8) or one(2)
                6 -> 0xFF000000.toInt() or (pair(0) shl 16) or (pair(2) shl 8) or pair(4)
                8 -> (pair(6) shl 24) or (pair(0) shl 16) or (pair(2) shl 8) or pair(4)
                else -> null
            }
        } catch (e: NumberFormatException) {
            null
        }
    }
}
