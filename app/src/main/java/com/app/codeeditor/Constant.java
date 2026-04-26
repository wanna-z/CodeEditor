package com.app.codeeditor;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

public class Constant {

    public static final int run_mode_java = 1;
    public static final int run_mode_python = 2;
    public static final int run_mode_html = 3;
    public static final int run_mode_c = 4;

    public static class Syntax {
        public static class Java {
            public static final Set<String> JAVA_KEYWORDS = new HashSet<>(Arrays.asList(
                    "abstract", "assert", "break", "case", "catch", "class",
                    "const", "continue", "default", "do", "else", "enum", "extends", "final",
                    "finally", "for", "goto", "if", "implements", "import", "instanceof",
                    "interface", "native", "new", "package", "private", "protected", "public",
                    "return", "static", "strictfp", "super", "switch", "synchronized", "this",
                    "throw", "throws", "transient", "try", "volatile", "while", "record",
                    "sealed", "non-sealed", "permits", "yield"
            ));

            public static final Set<String> JAVA_TYPE_KEYWORDS = new HashSet<>(Arrays.asList(
                    "int", "long", "boolean", "byte", "char", "float", "double", "short", "void", "var"
            ));
        }

        public static class Python {
            public static final Set<String> PYTHON_KEYWORDS = new HashSet<>(Arrays.asList(
                    "False", "None", "True", "and", "as", "assert", "async", "await",
                    "break", "class", "continue", "def", "del", "elif", "else",
                    "except", "finally", "for", "from", "global", "if", "import",
                    "in", "is", "lambda", "nonlocal", "not", "or", "pass", "raise",
                    "return", "try", "while", "with", "yield", "match", "case",  // Python 3.10+ 的match-case
                    "self", "cls"   // Python特殊关键字
            ));

            public static final Set<String> PYTHON_TYPE_KEYWORDS = new HashSet<>(Arrays.asList(
                    "int", "float", "complex", "str", "list", "tuple", "range",
                    "dict", "set", "frozenset", "bool", "bytes", "bytearray",
                    "memoryview", "NoneType", "Ellipsis", "NotImplemented"
            ));

            public static final Set<String> PYTHON_BUILTIN_FUNCTIONS = new HashSet<>(Arrays.asList(
                    "abs", "all", "any", "ascii", "bin", "bool", "breakpoint", "bytearray", "bytes",
                    "callable", "chr", "classmethod", "compile", "complex", "delattr", "dict", "dir",
                    "divmod", "enumerate", "eval", "exec", "filter", "float", "format", "frozenset",
                    "getattr", "globals", "hasattr", "hash", "help", "hex", "id", "input", "int",
                    "isinstance", "issubclass", "iter", "len", "list", "locals", "map", "max",
                    "memoryview", "min", "next", "object", "oct", "open", "ord", "pow", "print",
                    "property", "range", "repr", "reversed", "round", "set", "setattr", "slice",
                    "sorted", "staticmethod", "str", "sum", "super", "tuple", "type", "vars", "zip"
            ));
        }

        public static class JavaScript {
            public static final Set<String> JAVASCRIPT_KEYWORDS = new HashSet<>(Arrays.asList(
                    "abstract", "arguments", "async", "await", "boolean", "break", "byte", "case", "catch",
                    "char", "class", "const", "continue", "debugger", "default", "delete", "do", "double",
                    "else", "enum", "eval", "export", "extends", "final", "finally", "float",
                    "for", "function", "goto", "if", "implements", "import", "in", "instanceof", "int",
                    "interface", "let", "long", "native", "new", "package", "private", "protected",
                    "public", "return", "short", "static", "super", "switch", "synchronized", "this",
                    "throw", "throws", "transient", "try", "typeof", "var", "void", "volatile",
                    "while", "with", "yield", "true", "false", "null"
            ));

            public static final Set<String> JAVASCRIPT_BUILTIN_OBJECTS = new HashSet<>(Arrays.asList(
                    "Array", "Date", "hasOwnProperty", "Infinity", "isFinite", "isNaN",
                    "isPrototypeOf", "length", "Math", "NaN", "name", "Number", "Object", "prototype",
                    "String", "toString", "undefined", "valueOf", "console", "document", "window",
                    "navigator", "JSON", "Promise", "Set", "Map", "WeakSet", "WeakMap", "Symbol",
                    "Proxy", "Reflect", "Intl", "ArrayBuffer", "DataView", "Float32Array", "Float64Array",
                    "Int8Array", "Int16Array", "Int32Array", "Uint8Array", "Uint16Array", "Uint32Array",
                    "Uint8ClampedArray",
                    "parseFloat", "parseInt", "decodeURI", "decodeURIComponent", "encodeURI",
                    "encodeURIComponent", "escape", "unescape", "alert", "setTimeout", "setInterval",
                    "clearTimeout", "clearInterval"
            ));
        }

        public static class Css {
            public static final Set<String> CSS_KEYWORDS = new HashSet<>(Arrays.asList(
                    // 通用值
                    "inherit", "initial", "unset", "revert",
                    // 颜色关键字
                    "transparent", "currentColor",
                    // 尺寸关键字
                    "auto", "none", "0", "100%",
                    // 显示属性值
                    "block", "inline", "inline-block", "flex", "inline-flex", "grid", "inline-grid",
                    "table", "inline-table", "table-cell", "table-row", "list-item",
                    // 位置属性值
                    "static", "relative", "absolute", "fixed", "sticky",
                    // 浮动属性值
                    "left", "right", "none",
                    // 清除属性值
                    "both", "left", "right", "none",
                    // 盒模型属性值
                    "content-box", "border-box",
                    // 字体属性值
                    "normal", "bold", "bolder", "lighter", "italic", "oblique",
                    // 文本对齐属性值
                    "left", "right", "center", "justify", "justify-all", "start", "end",
                    // 文本装饰属性值
                    "underline", "overline", "line-through", "none",
                    // 文本转换属性值
                    "capitalize", "uppercase", "lowercase", "none",
                    // 可见性属性值
                    "visible", "hidden", "collapse",
                    // 光标属性值
                    "default", "pointer", "text", "move", "wait", "help", "not-allowed",
                    // 溢出属性值
                    "visible", "hidden", "scroll", "auto",
                    // 白空间属性值
                    "normal", "nowrap", "pre", "pre-wrap", "pre-line",
                    // 方向属性值
                    "ltr", "rtl",
                    // 用户选择属性值
                    "auto", "none", "text", "all", "contain",
                    // 弹性盒布局属性值
                    "row", "row-reverse", "column", "column-reverse",
                    "nowrap", "wrap", "wrap-reverse",
                    "flex-start", "flex-end", "center", "space-between", "space-around", "space-evenly",
                    "stretch", "baseline",
                    // 网格布局属性值
                    "repeat", "minmax", "min-content", "max-content", "auto-fill", "auto-fit",
                    // 变换属性值
                    "translate", "translateX", "translateY", "translateZ", "translate3d",
                    "scale", "scaleX", "scaleY", "scaleZ", "scale3d",
                    "rotate", "rotateX", "rotateY", "rotateZ", "rotate3d",
                    "skew", "skewX", "skewY",
                    "perspective", "matrix", "matrix3d",
                    // 颜色关键字
                    "black", "white", "red", "green", "blue", "yellow", "orange",
                    "purple", "pink", "brown", "gray", "grey", "silver", "gold",
                    "aqua", "cyan", "magenta", "fuchsia", "lime", "maroon", "navy",
                    "olive", "teal", "violet", "indigo", "coral", "tomato", "wheat",
                    "aliceblue", "antiquewhite", "aquamarine", "azure", "beige",
                    "bisque", "blanchedalmond", "blueviolet", "burlywood", "cadetblue",
                    "chartreuse", "chocolate", "cornflowerblue", "cornsilk", "crimson",
                    "darkblue", "darkcyan", "darkgoldenrod", "darkgray", "darkgreen",
                    "darkgrey", "darkkhaki", "darkmagenta", "darkolivegreen", "darkorange",
                    "darkorchid", "darkred", "darksalmon", "darkseagreen", "darkslateblue",
                    "darkslategray", "darkslategrey", "darkturquoise", "darkviolet",
                    "deeppink", "deepskyblue", "dimgray", "dimgrey", "dodgerblue",
                    "firebrick", "floralwhite", "forestgreen", "gainsboro", "ghostwhite",
                    "goldenrod", "greenyellow", "honeydew", "hotpink", "indianred",
                    "ivory", "khaki", "lavender", "lavenderblush", "lawngreen",
                    "lemonchiffon", "lightblue", "lightcoral", "lightcyan",
                    "lightgoldenrodyellow", "lightgray", "lightgreen", "lightgrey",
                    "lightpink", "lightsalmon", "lightseagreen", "lightskyblue",
                    "lightslategray", "lightslategrey", "lightsteelblue", "lightyellow",
                    "limegreen", "linen", "mediumaquamarine", "mediumblue", "mediumorchid",
                    "mediumpurple", "mediumseagreen", "mediumslateblue", "mediumspringgreen",
                    "mediumturquoise", "mediumvioletred", "midnightblue", "mintcream",
                    "mistyrose", "moccasin", "navajowhite", "oldlace", "olivedrab",
                    "orangered", "orchid", "palegoldenrod", "palegreen", "paleturquoise",
                    "palevioletred", "papayawhip", "peachpuff", "peru", "plum",
                    "powderblue", "rosybrown", "royalblue", "saddlebrown", "salmon",
                    "sandybrown", "seagreen", "seashell", "sienna", "skyblue",
                    "slateblue", "slategray", "slategrey", "snow", "springgreen",
                    "steelblue", "tan", "thistle", "turquoise", "wheat", "whitesmoke",
                    "yellowgreen"
            ));

            // CSS 单位
            public static final Set<String> CSS_UNITS = new HashSet<>(Arrays.asList(
                    "px", "em", "rem", "%", "vh", "vw", "vmin", "vmax", "ch", "ex", "cm", "mm", "in",
                    "pt", "pc", "deg", "rad", "grad", "turn", "s", "ms", "Hz", "kHz", "dpi", "dpcm", "dppx"
            ));

        }

        public static class C {
            // 在文件开头的关键字集合部分添加C/C++关键字
            public static final Set<String> C_KEYWORDS = new HashSet<>(Arrays.asList(
                    // 基本关键字
                    "alignas", "alignof", "and", "and_eq", "asm", "auto", "bitand", "bitor",
                    "bool", "break", "case", "catch", "char", "char8_t", "char16_t", "char32_t",
                    "class", "compl", "concept", "const", "consteval", "constexpr", "const_cast",
                    "continue", "co_await", "co_return", "co_yield", "decltype", "default", "delete",
                    "do", "double", "dynamic_cast", "else", "enum", "explicit", "export", "extern",
                    "false", "float", "for", "friend", "goto", "if", "inline", "int", "long",
                    "mutable", "namespace", "new", "noexcept", "not", "not_eq", "nullptr", "operator",
                    "or", "or_eq", "private", "protected", "public", "register", "reinterpret_cast",
                    "requires", "return", "short", "signed", "sizeof", "static", "static_assert",
                    "static_cast", "struct", "switch", "template", "this", "thread_local", "throw",
                    "true", "try", "typedef", "typeid", "typename", "union", "unsigned", "using",
                    "virtual", "void", "volatile", "wchar_t", "while", "xor", "xor_eq", "final", "override",
                    // C++20新增
                    "consteval", "constinit", "requires", "concept",
                    // C++23新增
                    "static_assert", "alignas"
            ));
            public static final Set<String> C_TYPE_KEYWORDS = new HashSet<>(Arrays.asList(
                    "int", "long", "short", "char", "wchar_t", "char8_t", "char16_t", "char32_t",
                    "bool", "float", "double", "void", "auto", "size_t", "ptrdiff_t",
                    "int8_t", "int16_t", "int32_t", "int64_t",
                    "uint8_t", "uint16_t", "uint32_t", "uint64_t",
                    "intptr_t", "uintptr_t", "nullptr_t", "max_align_t",
                    "int_fast8_t", "int_fast16_t", "int_fast32_t", "int_fast64_t",
                    "uint_fast8_t", "uint_fast16_t", "uint_fast32_t", "uint_fast64_t",
                    "int_least8_t", "int_least16_t", "int_least32_t", "int_least64_t",
                    "uint_least8_t", "uint_least16_t", "uint_least32_t", "uint_least64_t",
                    "intmax_t", "uintmax_t",
                    // 标准库函数
                    "printf", "scanf", "malloc", "free", "calloc", "realloc",
                    "strlen", "strcpy", "strncpy", "strcat", "strncat", "strcmp", "strncmp",
                    "memcpy", "memmove", "memset", "memcmp",
                    "fopen", "fclose", "fread", "fwrite", "fprintf", "fscanf",
                    "getchar", "putchar", "gets", "puts", "getc", "putc",
                    "sin", "cos", "tan", "sqrt", "pow", "exp", "log",
                    // C++标准库
                    "cout", "cin", "cerr", "clog", "endl",
                    "string", "vector", "list", "map", "set", "unordered_map", "unordered_set",
                    "shared_ptr", "unique_ptr", "weak_ptr", "make_shared", "make_unique"
            ));

            public static final Set<String> C_PREPROCESSOR_DIRECTIVES = new HashSet<>(Arrays.asList(
                    "#include", "#define", "#undef", "#if", "#ifdef", "#ifndef",
                    "#else", "#elif", "#endif", "#line", "#error", "#pragma",
                    "#warning", "#region", "#endregion"
            ));
        }

        public static class Smali {

            public static final Set<String> SMALI_BASIC_TYPES = new HashSet<>(Arrays.asList(
                    "V", "Z", "B", "S", "C", "I", "J", "F", "D"
            ));

            public static final Set<String> SMALI_DIRECTIVES = new HashSet<>(Arrays.asList(
                    ".class", ".super", ".implements", ".source", ".field", ".method", ".end", ".annotation",
                    ".end annotation", ".param", ".end param", ".local", ".line", ".prologue", ".registers",
                    ".catch", ".catchall", ".array-data", ".end array-data", ".packed-switch", ".end packed-switch",
                    ".sparse-switch", ".end sparse-switch", ".enum", ".end enum", ".subannotation", ".end subannotation"
            ));

            public static final Set<String> SMALI_KEYWORDS = new HashSet<>(Arrays.asList(
                    "public", "private", "protected", "static", "final", "abstract",
                    "synthetic", "bridge", "varargs", "native", "interface", "enum",
                    "annotation", "constructor", "declared-synchronized", "volatile",
                    "transient", "synchronized", "strictfp", "transient"
            ));

            public static final Set<String> SMALI_OPCODES = new HashSet<>(Arrays.asList(
                    /* 0x00 */
                    "nop", "move", "move/from16", "move/16", "move-wide", "move-wide/from16", "move-wide/16",
                    "move-object", "move-object/from16", "move-object/16", "move-result", "move-result-wide", "move-result-object",
                    "move-exception", "return-void", "return", "return-wide", "return-object",
                    /* 0x12 */
                    "const/4", "const/16", "const", "const/high16", "const-wide/16", "const-wide/32", "const-wide", "const-wide/high16",
                    "const-string", "const-string/jumbo", "const-class",
                    /* 0x1D */
                    "monitor-enter", "monitor-exit", "check-cast", "instance-of", "array-length", "new-instance", "new-array",
                    "filled-new-array", "filled-new-array/range", "fill-array-data",
                    /* 0x27 */
                    "throw", "goto", "goto/16", "goto/32", "packed-switch", "sparse-switch",
                    /* 0x2D */
                    "cmpl-float", "cmpg-float", "cmpl-double", "cmpg-double", "cmp-long",
                    /* 0x32 */
                    "if-eq", "if-ne", "if-lt", "if-ge", "if-gt", "if-le", "if-eqz", "if-nez", "if-ltz", "if-gez", "if-gtz", "if-lez",
                    /* 0x44 */
                    "aget", "aget-wide", "aget-object", "aget-boolean", "aget-byte", "aget-char", "aget-short",
                    "aput", "aput-wide", "aput-object", "aput-boolean", "aput-byte", "aput-char", "aput-short",
                    /* 0x52 */
                    "iget", "iget-wide", "iget-object", "iget-boolean", "iget-byte", "iget-char", "iget-short",
                    "iput", "iput-wide", "iput-object", "iput-boolean", "iput-byte", "iput-char", "iput-short",
                    /* 0x60 */
                    "sget", "sget-wide", "sget-object", "sget-boolean", "sget-byte", "sget-char", "sget-short",
                    "sput", "sput-wide", "sput-object", "sput-boolean", "sput-byte", "sput-char", "sput-short",
                    /* 0x6E */
                    "invoke-virtual", "invoke-super", "invoke-direct", "invoke-static", "invoke-interface",
                    "invoke-virtual/range", "invoke-super/range", "invoke-direct/range", "invoke-static/range", "invoke-interface/range",
                    /* 0x77 */
                    "neg-int", "not-int", "neg-long", "not-long", "neg-float", "neg-double",
                    "int-to-long", "int-to-float", "int-to-double", "long-to-int", "long-to-float", "long-to-double",
                    "float-to-int", "float-to-long", "float-to-double", "double-to-int", "double-to-long", "double-to-float",
                    "int-to-byte", "int-to-char", "int-to-short",
                    /* 0x90 */
                    "add-int", "sub-int", "mul-int", "div-int", "rem-int", "and-int", "or-int", "xor-int", "shl-int", "shr-int", "ushr-int",
                    "add-long", "sub-long", "mul-long", "div-long", "rem-long",
                    "and-long", "or-long", "xor-long", "shl-long", "shr-long", "ushr-long",
                    "add-float", "sub-float", "mul-float", "div-float", "rem-float",
                    "add-double", "sub-double", "mul-double", "div-double", "rem-double",
                    /* 0xB0 */
                    "add-int/2addr", "sub-int/2addr", "mul-int/2addr", "div-int/2addr", "rem-int/2addr",
                    "and-int/2addr", "or-int/2addr", "xor-int/2addr", "shl-int/2addr", "shr-int/2addr", "ushr-int/2addr",
                    "add-long/2addr", "sub-long/2addr", "mul-long/2addr", "div-long/2addr", "rem-long/2addr",
                    "and-long/2addr", "or-long/2addr", "xor-long/2addr", "shl-long/2addr", "shr-long/2addr", "ushr-long/2addr",
                    "add-float/2addr", "sub-float/2addr", "mul-float/2addr", "div-float/2addr", "rem-float/2addr",
                    "add-double/2addr", "sub-double/2addr", "mul-double/2addr", "div-double/2addr", "rem-double/2addr",
                    /* 0xD0 */
                    "add-int/lit16", "rsub-int", "mul-int/lit16", "div-int/lit16", "rem-int/lit16",
                    "and-int/lit16", "or-int/lit16", "xor-int/lit16",
                    "add-int/lit8", "rsub-int/lit8", "mul-int/lit8", "div-int/lit8", "rem-int/lit8",
                    "and-int/lit8", "or-int/lit8", "xor-int/lit8", "shl-int/lit8", "shr-int/lit8", "ushr-int/lit8",
                    /* 0xE3 */
                    "execute-inline", "invoke-direct-empty",
                    "iget-quick", "iget-wide-quick", "iget-object-quick", "iput-quick", "iput-wide-quick", "iput-object-quick",
                    "invoke-virtual-quick", "invoke-virtual-quick/range", "invoke-super-quick", "invoke-super-quick/range",
                    /* Android 8+ / 9+ 新增 */
                    "invoke-polymorphic", "invoke-polymorphic/range", "invoke-custom", "invoke-custom/range",
                    /* 内部/占位（smali 可能遇到） */
                    "unused_3E", "unused_3F", "unused_40", "unused_41", "unused_42", "unused_43",
                    "unused_73", "unused_79", "unused_7A", "unused_E3", "unused_E4", "unused_E5",
                    "unused_E6", "unused_E7", "unused_E8", "unused_E9", "unused_EA", "unused_EB",
                    "unused_EC", "unused_ED", "unused_EF", "unused_F1", "unused_FC", "unused_FD", "unused_FE", "unused_FF"
            ));
        }

    }

}
