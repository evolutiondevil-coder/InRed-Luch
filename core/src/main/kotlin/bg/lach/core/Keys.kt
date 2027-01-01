package bg.lach.core

/** Функция на бутон с български надпис. Псевдонимите покриват изписванията в базата. */
enum class Key(val bg: String, vararg names: String) {
    POWER("Вкл/Изкл", "stby", "operate", "powa", "power", "pwr", "onoff", "poweronoff", "powertoggle", "standby", "powerstandby", "standbyon", "onstandby", "powerbutton", "powr", "kpower", "tvpower", "powertv", "tvpwr", "pow", "startstop", "power1", "po"),
    POWER_ON("Включи", "poweron", "on", "pwron", "turnon", "start", "onpower", "allon", "tvon", "discretepoweron", "discreteon"),
    POWER_OFF("Изключи", "poweroff", "off", "pwroff", "turnoff", "alloff", "tvoff", "discretepoweroff", "discreteoff"),
    VOL_UP("Звук +", "vol+", "volup", "volumeup", "volume+", "v+", "volu", "volinc", "kvolumeup", "tvvol+", "mastervolup", "volumeinc", "vol^", "tvvolup", "volp", "volplus"),
    VOL_DOWN("Звук −", "volumev", "volv", "vol-", "voldown", "volumedown", "volume-", "v-", "voldn", "volumedn", "vold", "voldec", "kvolumedown", "tvvol-", "mastervoldown", "volumedec", "tvvoldn", "tvvoldown", "volm", "volminus"),
    MUTE("Без звук", "mute", "muting", "kmute", "sound off", "quiet", "tvmute", "audiomute", "volmute", "mutetoggle"),
    CH_UP("Канал +", "chanelup", "channel^", "pmax", "ch+", "chup", "channelup", "channel+", "chnext", "p+", "prog+", "program+", "programup", "progup", "kchannelup", "pr+", "pageup", "chanup", "chu", "tvch+", "chinc", "ch^", "page+", "chan+", "channelpageup"),
    CH_DOWN("Канал −", "chaneldown", "channelv", "pmin", "ch-", "chdown", "channeldown", "channel-", "chprev", "p-", "prog-", "program-", "programdown", "progdown", "kchanneldown", "pr-", "pagedown", "chdn", "channeldn", "chandown", "chd", "tvch-", "chdec", "page-", "chan-", "chandn", "progdn", "channelpagedown", "pagedn"),
    UP("Нагоре", "up", "uparrow", "arrowup", "cursorup", "navup", "kup", "menuup", "dpadup", "curup", "cursoru", "upcursor", "joyup", "navigateup"),
    DOWN("Надолу", "dnarow", "downarow", "down", "downarrow", "arrowdown", "cursordown", "navdown", "kdown", "menudown", "dnarrow", "dn", "dpaddown", "curdown", "cursordn", "cursord", "downcursor", "arrowdn", "joydown", "navigatedown", "menudn", "navdn"),
    LEFT("Наляво", "left", "leftarrow", "arrowleft", "cursorleft", "navleft", "kleft", "menuleft", "dpadleft", "curleft", "cursorl", "leftcursor", "joyleft", "navigateleft", "ltarrow"),
    RIGHT("Надясно", "right", "rightarrow", "arrowright", "cursorright", "navright", "kright", "menuright", "dpadright", "curright", "cursorr", "rightcursor", "joyright", "navigateright", "rtarrow"),
    OK("OK", "enterok", "cursorok", "setok", "arrowok", "naventer", "okset", "ok", "enter", "select", "kok", "center", "kenter", "sel", "navselect", "naventer", "okselect", "enterselect", "selectenter", "menuselect", "okenter", "menuenter", "cursorenter", "cursorselect", "set", "navok", "entr", "ent", "confirm", "centre", "dpadcenter"),
    MENU("Меню", "menu", "kmenu", "mainmenu", "menuhome", "osd", "osdmenu", "menumain", "systemmenu", "sysmenu", "tvmenu", "mnu", "menuonoff"),
    BACK("Назад", "back", "return", "kback", "kreturn", "prevmenu", "backreturn", "returnback", "esc", "escape", "goback", "navback"),
    EXIT("Изход", "exit", "kexit", "quit", "close", "cancel", "clear", "menuexit", "exitmenu", "guideexit", "clearexit"),
    HOME("Начало", "home", "khome", "smarthub", "smart", "homemenu", "smarttv", "menusmart", "hub", "mhome", "launcher", "xmb"),
    INFO("Инфо", "info", "display", "kinfo", "information", "i", "status", "infodisplay", "osdinfo", "onscreen", "displayinfo", "osddisplay", "show info", "i+", "dispinfo", "disp"),
    GUIDE("Програма", "browse", "guide", "epg", "kepg", "tvguide", "gemstar", "guideepg", "programguide", "epgguide", "schedule"),
    SOURCE("Източник", "source", "input", "inputsource", "ksource", "tvvideo", "tvav", "inputselect", "sourceselect", "videosource", "select source", "avtv", "sourceinput", "inputs", "inp", "inputcycle", "antennacable", "tvinput", "extsource", "inputtoggle", "tvvcr", "sourceav", "src", "sources"),
    TV("ТВ", "tv", "ktv", "livetv", "watchtv", "tvinputtv", "tvradio", "tvr", "dtv", "atvdtv", "dtvatv"),
    N1("1", "1", "k1", "digit1", "num1", "key1", "number1", "one", "ch1", "no1"),
    N2("2", "2abc", "2", "k2", "digit2", "num2", "key2", "number2", "two", "ch2", "no2"),
    N3("3", "3def", "3", "k3", "digit3", "num3", "key3", "number3", "three", "ch3", "no3"),
    N4("4", "4ghi", "4", "k4", "digit4", "num4", "key4", "number4", "four", "ch4", "no4"),
    N5("5", "5jkl", "5", "k5", "digit5", "num5", "key5", "number5", "five", "ch5", "no5"),
    N6("6", "6mno", "6", "k6", "digit6", "num6", "key6", "number6", "six", "ch6", "no6"),
    N7("7", "7pqrs", "7", "k7", "digit7", "num7", "key7", "number7", "seven", "ch7", "no7"),
    N8("8", "8tuv", "8", "k8", "digit8", "num8", "key8", "number8", "eight", "ch8", "no8"),
    N9("9", "9wxyz", "9", "k9", "digit9", "num9", "key9", "number9", "nine", "ch9", "no9"),
    N0("0", "0", "k0", "digit0", "num0", "key0", "number0", "zero", "ch0", "010", "100", "0/10", "no0"),
    DASH("−/−−", "dash", "-/--", "--", "-", "+10", "+100", "10+", "digits", "dot", ".", "plus10", "-/--/---", "1-", "10", "over10", "100+", "plus100", "dashdash"),
    LAST("Последен канал", "last", "prevch", "prech", "lastch", "previouschannel", "chprevious", "jump", "swap", "qview", "chreturn", "recallch", "lastchannel", "channelprevious", "flashback", "quickview", "qv", "prevchannel", "recall", "alt"),
    LIST("Списък", "chlist", "list", "channellist", "klist", "programlist"),
    FAV("Любими", "fav", "favorite", "favorites", "favourite", "favourites", "favch", "favchannel", "favor", "kfavorite", "channelfavorite", "fav+"),
    RED("Червен", "red", "kred", "btnred", "ared", "redbutton", "r", "colorred", "reda", "fred", "redkey", "f1red"),
    GREEN("Зелен", "green", "kgreen", "btngreen", "bgreen", "greenbutton", "g", "colorgreen", "greenkey", "greenb"),
    YELLOW("Жълт", "yellow", "kyellow", "btnyellow", "cyellow", "yellowbutton", "y", "coloryellow", "yellowkey", "yellowc", "yel"),
    BLUE("Син", "blue", "kblue", "btnblue", "dblue", "bluebutton", "b", "colorblue", "bluekey", "blued", "blu"),
    PLAY("Пусни", "play", "kplay", "forwardplay", "playforward", "playfwd", "dvdplay", "cdplay"),
    PAUSE("Пауза", "pausetoggle", "pause", "kpause", "still", "pausestill", "freezepause", "stillpause", "pausestep"),
    PLAY_PAUSE("Пусни/Пауза", "playpause", "kplaypause", "pauseplay", "playpa", "playstop"),
    STOP("Стоп", "stop", "kstop", "dvdstop", "cdstop"),
    REC("Запис", "rec", "record", "krecord", "recording", "dvr", "pvr", "timeshift", "recordtv"),
    REW("Превърти назад", "fbw", "rew", "rewind", "krewind", "fastback", "fbwd", "rwd", "fr", "searchback", "fastrewind", "rsearch", "rsrch", "scanrev", "reverse", "searchrev", "rscan", "fb", "scan-", "searchreverse", "rev", "fastreverse", "backward", "frev", "scanreverse", "search-", "frew", "fastbackward", "ffrev"),
    FF("Превърти напред", "ff", "forward", "fastforward", "ffwd", "fwd", "kfastforward", "fastfwd", "searchfwd", "scanfwd", "fsearch", "fsrch", "searchforward", "fscan", "scan+", "scanforward", "search+", "ffw", "fwrd", "ffd", "scanff"),
    PREV("Предишен", "prev", "previous", "skipback", "kprevious", "skipprev", "skip-", "prevtrack", "trackprev", "rtrk", "track-", "trackdown", "skiprev", "chapterprev", "rskip", "previoustrack", "skipprevious", "backskip", "chapter-", "skipreverse", "last track", "replay", "instantreplay", "skipdown", "trackdn", "skipdn", "indexprev", "revskip", "prevchapter", "chapterdown", "skipbackward", "skiprew", "reverseskip"),
    NEXT("Следващ", "next", "skipforward", "knext", "skipfwd", "skip+", "skipnext", "nexttrack", "tracknext", "ftrk", "track+", "trackup", "chapternext", "fskip", "skip", "chapter+", "advance", "skipff", "skipup", "indexnext", "fwdskip", "nextchapter", "chapterup", "forwardskip"),
    EJECT("Извади", "eject", "openclose", "open", "keject", "ejectclose", "opcl", "dvdopenclose", "opentray"),
    SUBTITLE("Субтитри", "subtitle", "subtitles", "sub", "cc", "caption", "ksubtitle", "captions", "subt", "closedcaption", "subtitleonoff", "ccad", "subttl", "stitle", "subtitel"),
    AUDIO("Аудио", "audio", "kaudio", "language", "lang", "dual", "ii", "iii", "audiotrack", "mts", "mtssap", "sap", "nicam", "stereo", "audiolang", "soundtrack", "dual i ii"),
    TEXT("Телетекст", "text", "teletext", "ktext", "ttx", "txt", "ttxmix", "tvtext", "ttxt", "textmix", "tt"),
    ASPECT("Формат", "resize", "displaymode", "aspect", "format", "ratio", "psize", "aspectratio", "kaspect", "wide", "screensize", "picsize", "picturesize", "arc", "size", "screen", "screenmode", "169", "widemode", "screenformat", "aspectcontrol"),
    ZOOM("Мащаб", "zm+", "zoom", "kzoom", "zoom+", "zoomin", "ezoom", "zoomup"),
    ZOOM_OUT("Мащаб −", "zm-", "zoom-", "zoomout", "zoomdown"),
    PICTURE("Картина", "picture", "pmode", "picturemode", "pic", "picmode", "ppmode", "kpicture", "imagemode", "image", "videomode", "pp"),
    SOUND("Звук", "sound", "smode", "soundmode", "audiomode", "surround", "eq", "equalizer", "soundeffect", "ksound", "srs", "dsp", "effect", "soundfield", "surroundmode", "dolby", "spmode", "listeningmode"),
    SLEEP("Таймер сън", "sleep", "ksleep", "sleeptimer", "sleepmode"),
    TIMER("Таймер", "timer", "ktimer", "time", "clock", "time+", "timerset", "timing", "timeron", "delay", "timerup"),
    SETTINGS("Настройки", "system", "settings", "setup", "setting", "ksettings", "tools", "tool", "options", "option", "quickmenu", "qmenu", "opt", "config", "qsettings", "tvsetup", "control", "settingsmenu", "quicksettings"),
    APPS("Приложения", "apps", "app", "myapps", "applications", "kapps", "application"),
    NETFLIX("Netflix", "netflix"), YOUTUBE("YouTube", "youtube", "utube"), PRIME("Prime Video", "primevideo", "prime", "amazon", "amazonprime", "amazonprimevideo", "primevid"),
    DISNEY("Disney+", "disney", "disney+", "disneyplus"), INTERNET("Интернет", "internet", "browser", "www", "netcast", "web", "netcasttv", "viera link internet"),
    HDMI("HDMI", "hdmi", "khdmi", "hdmiinput", "hdmitoggle", "hdmisource"),
    HDMI1("HDMI 1", "hdmi1", "inputhdmi1", "hdmiinput1", "sourcehdmi1"), HDMI2("HDMI 2", "hdmi2", "inputhdmi2", "hdmiinput2", "sourcehdmi2"),
    HDMI3("HDMI 3", "hdmi3", "inputhdmi3", "hdmiinput3", "sourcehdmi3"), HDMI4("HDMI 4", "hdmi4", "inputhdmi4", "hdmiinput4", "sourcehdmi4"),
    AV("AV", "av", "av1", "video", "video1", "ext", "ext1", "scart", "inputav", "composite"), VGA("VGA/PC", "vga", "pc", "rgb", "computer", "pcvga", "computer1", "dsub", "vga1", "pc1", "rgb1"),
    COMPONENT("Компонентен", "component", "ypbpr", "component1", "comp", "compon"), USB("USB", "usb", "kusb", "media", "mediaplayer", "usbmedia", "medias"),
    BLUETOOTH("Bluetooth", "bluetooth", "bt", "pair", "pairing", "bluetoothpair", "btpair"), AUX("AUX", "aux", "aux1", "auxin", "line", "linein", "line1", "analog"),
    OPTICAL("Оптичен", "optical", "digital", "opt1", "coaxial", "opticalin", "digitalin", "coax", "spdif"),
    RADIO("Радио", "radio", "tuner", "fm", "fmam", "amfm", "fmradio", "tunerfm", "am", "band"), CD("CD", "cd", "cdinput"), PHONO("Грамофон", "phono"), DVD("DVD", "dvd", "bd", "bdp", "bluray", "bddvd"),
    TOP_MENU("Меню на диска", "topmenu", "title", "discmenu", "titlemenu", "dvdmenu", "popup", "popupmenu", "topmenutitle", "titletopmenu"), REPEAT("Повтори", "rpt", "repeatab", "repeat", "again", "krepeat", "loop", "abrepeat", "ab"), SHUFFLE("Разбъркай", "shuffle", "random"),
    BASS_UP("Бас +", "bass+", "bassup", "woofer+", "sub+", "subwoofer+", "subup", "subwooferup", "wooferup"), BASS_DOWN("Бас −", "bass-", "bassdown", "woofer-", "sub-", "subwoofer-", "subdown", "bassdn", "subwooferdown", "wooferdown"),
    TREBLE_UP("Високи +", "treble+", "trebleup", "treb+"), TREBLE_DOWN("Високи −", "treble-", "trebledown", "treb-", "trebledn"),
    MODE("Режим", "mode", "kmode", "function", "func", "fnmode", "acmode", "fanmode", "modes"),
    SPEED("Скорост", "speed", "fanspeed", "fan", "windspeed", "speedtoggle", "wind", "fanonoff", "speedcycle", "airflow", "airspeed"), SPEED_UP("Скорост +", "speed+", "speedup", "fan+", "fanup", "fanspeedup", "fanspeed+", "faster", "quick", "wind+", "fanhigher"), SPEED_DOWN("Скорост −", "speed-", "speeddown", "fan-", "fandown", "fanspeeddown", "fanspeed-", "slower", "wind-", "fandn"),
    LOW("Ниска", "low", "fanlow", "lo", "speedlow", "lowspeed", "min"), MEDIUM("Средна", "medium", "med", "fanmedium", "mid", "fanmed", "middle", "speedmedium"), HIGH("Висока", "high", "fanhigh", "hi", "speedhigh", "highspeed", "max"),
    SWING("Въртене", "swing", "oscillate", "osc", "oscillation", "rotate", "oscillating", "swingonoff", "shake", "oscil", "swingmode", "swingv", "verticalswing", "swingh", "osctoggle", "rotation"),
    TEMP_UP("Градуси +", "temp+", "tempup", "temperatureup", "hotter", "warmer", "heat+", "temperature+", "tup", "tempincrease", "increasetemp", "heatup"), TEMP_DOWN("Градуси −", "temp-", "tempdown", "temperaturedown", "colder", "cooler", "heat-", "temperature-", "tdown", "tempdn", "tempdecrease", "decreasetemp", "heatdown"),
    COOL("Охлаждане", "cool", "cooling", "cold", "coolmode"), HEAT("Отопление", "heat", "heating", "heater", "hot", "heatmode", "heatonoff"), DRY("Изсушаване", "dry", "dehumidify", "dh", "dehumidifier"), AUTO("Авто", "auto", "automatic", "autoadjust", "autosync", "autosetup", "autoset", "autosource", "autoimage", "autopic"),
    TURBO("Турбо", "turbo", "boost", "powerful", "jet", "highpower"), ECO("Еко", "eco", "energysaving", "energy", "ecomode", "energysaver", "powersave", "esaver", "saving", "economy", "eenergy"), ION("Йонизатор", "ion", "ionizer", "ioniser", "anion", "ions", "ionize", "plasma"), NATURAL("Естествен вятър", "natural", "naturalwind", "breeze", "nature", "sleepwind", "natural wind"), HUMIDITY("Влажност", "humidity", "humidify", "mist", "humid"),
    LIGHT("Светлина", "light", "lights", "lightonoff", "lamp", "led", "lighttoggle", "backlight", "illumination", "dimmer", "lightpower", "lightonoff"), BRIGHT_UP("По-ярко", "brighter", "bright+", "brightnessup", "brightup", "bri+", "dimup", "brightness+", "brightness", "dim+", "lightup", "brigthnessup", "brightnesup", "light+"), BRIGHT_DOWN("По-тъмно", "bright-", "brightnessdown", "brightdown", "bri-", "dim", "darker", "dimdown", "brightness-", "dimmerdown", "dim-", "lightdown", "brightdn", "dimmer-", "light-"),
    WHITE("Бяло", "white", "w", "colorwhite"), WARM("Топла", "warm", "warmwhite", "ww", "warmer light"), COLD_LIGHT("Студена", "coldwhite", "coolwhite", "cw"), ORANGE("Оранжево", "orange"), PURPLE("Лилаво", "purple", "violet", "colorpurple"), PINK("Розово", "pink", "magenta"), CYAN("Синьозелено", "cyan", "teal", "turquoise", "aqua", "lightblue"),
    FLASH("Мигане", "flash", "flashing", "blink"), STROBE("Стробоскоп", "strobe"), FADE("Преливане", "fade", "fade7", "breath", "breathing"), SMOOTH("Плавно", "smooth"), JUMP("Смяна на цвят", "jump3", "jump7", "multicolor", "colorchange"), MUSIC("Музика", "music", "music1", "musicmode"), DIY("Собствен", "diy1", "diy"),
    FREEZE("Замрази", "freeze", "hold", "stillfreeze", "freezeframe"), BLANK("Скрий картината", "blank", "avmute", "picturemute", "eblank", "hide", "ablank", "picmute", "shutter", "blankscreen", "avblank", "videomute"), KEYSTONE_UP("Трапец +", "keystone+", "keystoneup", "keystone", "trapezoid+", "vkeystone+", "keystonev+"), KEYSTONE_DOWN("Трапец −", "keystone-", "keystonedown", "trapezoid-", "vkeystone-", "keystonev-"), FOCUS_UP("Фокус +", "foc+", "focus+", "focusup", "focus", "focusin"), FOCUS_DOWN("Фокус −", "foc-", "focus-", "focusdown", "focusout"),
    PHOTO("Снимай", "photo", "shoot", "capture", "takephoto", "shutterrelease", "takepicture", "trigger", "release", "takeapicture", "snap"), VIDEO_REC("Видео", "startstopvideo", "videorec", "recvideo", "startvideo"),
    DOCK("Към базата", "dock", "charge", "gohome", "returntobase", "homebase", "recharge", "charging", "returnhome"), SPOT("Точково", "spot", "spotclean", "spiral"), CLEAN("Почисти", "clean", "cleaning", "autoclean", "startclean", "edge", "maxclean", "selfclean"),
    PIP("Картина в картина", "pip", "piponoff", "pippop"), THREE_D("3D", "3d", "3dmode", "threed"), GAME("Игри", "game", "gamemode"), HELP("Помощ", "help", "ehelp", "usermanual", "emanual"), AD("Описание", "ad", "audiodescription"), SMOKE("Пушек", "smoke", "fog"), FLAME("Пламък", "flame", "flame+", "fire", "flameup", "flameeffect"), LOCK("Заключи", "lock", "childlock", "keylock", "parentallock");

    val aliases: List<String> = names.toList()

    companion object {
        private val byName: Map<String, Key> = HashMap<String, Key>().apply {
            for (k in Key.entries) { putIfAbsent(squash(k.name), k); for (a in k.aliases) putIfAbsent(squash(a), k) }
        }

        /** Малки букви без разделители; „+“ и „−“ се пазят, защото носят смисъл. */
        private fun squash(s: String): String {
            val t = s.trim().lowercase()
            val sb = StringBuilder()
            for (i in t.indices) {
                val c = t[i]
                if (c.isLetterOrDigit() || c == '+' || c == '^') sb.append(c)
                else if (c == '-' && (i == t.length - 1 || (i == 0 && t.length > 1))) sb.append('-')
            }
            return if (sb.isEmpty()) t else sb.toString()
        }

        fun of(name: String): Key? {
            val s = squash(name)
            byName[s]?.let { return it }
            ARROWS.matchEntire(name.trim().lowercase())?.let { m -> return when (m.groupValues[1]) { "<<" -> REW; ">>" -> FF; "|<<", "<<|" -> PREV; else -> NEXT } }
            if (s.startsWith("+") || s.startsWith("-")) byName[s.drop(1) + s[0]]?.let { return it }
            // „Vol_dn 2“, „KEY_VOLUMEUP“, „Btn Mute“
            for (p in PREFIXES) if (s.startsWith(p) && s.length > p.length) byName[s.drop(p.length)]?.let { return it }
            // „VOL_DWN“, „Brightness_dn“, „VOLUME_PLUS“, „STOP (raw)“, „ChnDn“
            var t = s.removeSuffix("raw").replace("dwn", "down").replace("donw", "down").replace("chn", "ch").replace("channnel", "channel").replace("rigth", "right")
            if (t.length > 3 && t.endsWith("dn")) t = t.dropLast(2) + "down"
            t = t.replace(Regex("plus$"), "+").replace(Regex("minus$"), "-")
            return if (t != s && t.length > 1) byName[t] else null
        }

        private val ARROWS = Regex("(?:scan|search|ff|rew|cue|review|skip|track)?[ _]?(\\|<<|<<\\||>>\\||\\|>>|<<|>>)")
        private val PREFIXES = listOf("key", "btn", "button", "ir", "remote", "tv", "cmd")

        val DIGITS = listOf(N0, N1, N2, N3, N4, N5, N6, N7, N8, N9)
        val COLORS = listOf(RED, GREEN, YELLOW, BLUE)
        val DPAD = listOf(UP, DOWN, LEFT, RIGHT, OK)
        val MEDIA = listOf(PREV, REW, PLAY, PLAY_PAUSE, PAUSE, STOP, FF, NEXT, REC, EJECT)
    }
}

/** Чести надписи, за които няма отделна функция. */
private val WORDS: Map<String, String> = mapOf(
    "search" to "Търси", "angle" to "Ъгъл", "program" to "Програмирай", "prog" to "Програмирай", "scan" to "Сканирай", "tape" to "Касета", "reset" to "Нулирай", "counterreset" to "Нулирай брояча", "memory" to "Памет", "memo" to "Памет", "mem" to "Памет",
    "tune" to "Настройка", "tuning" to "Настройка", "tuner" to "Тунер", "index" to "Индекс", "sat" to "Сателит", "tvsat" to "ТВ/Сателит", "cable" to "Кабелна", "cblsat" to "Кабелна/Сателит", "stb" to "Приемник", "test" to "Тест", "testtone" to "Пробен тон",
    "preset" to "Запаметен", "goto" to "Отиди на", "store" to "Запомни", "save" to "Запази", "step" to "Стъпка", "fstep" to "Стъпка напред", "rstep" to "Стъпка назад", "disc" to "Диск", "discskip" to "Смени диска", "delete" to "Изтрий", "erase" to "Изтрий", "edit" to "Редактирай",
    "direct" to "Директно", "check" to "Провери", "intro" to "Начало на песен", "frame" to "Кадър", "reveal" to "Покажи", "playmode" to "Режим на пускане", "normal" to "Нормално", "standard" to "Стандартно", "slow" to "Бавно", "slowmotion" to "Бавен кадър", "marker" to "Отметка", "mark" to "Отметка", "bookmark" to "Отметка",
    "track" to "Песен", "tracking" to "Настройка на лентата", "svideo" to "S-Video", "update" to "Обнови", "ch" to "Канал", "movie" to "Филм", "music" to "Музика", "sport" to "Спорт", "sports" to "Спорт", "news" to "Новини", "vol" to "Звук", "night" to "Нощ", "nightmode" to "Нощен режим", "mono" to "Моно", "pipswap" to "Размени картините", "swap" to "Размени",
    "input" to "Вход", "in" to "Вход", "video" to "Видео", "vid" to "Видео", "continue" to "Продължи", "resume" to "Продължи", "position" to "Позиция", "minus" to "Минус", "plus" to "Плюс", "muteon" to "Спри звука", "muteoff" to "Пусни звука", "color" to "Цвят", "colour" to "Цвят", "tint" to "Нюанс", "contrast" to "Контраст", "cont" to "Контраст", "bright" to "Яркост", "brightness" to "Яркост", "sharpness" to "Острота", "saturation" to "Наситеност",
    "bass" to "Бас", "treble" to "Високи", "tone" to "Тембър", "balance" to "Баланс", "center" to "Център", "rear" to "Задни", "surr" to "Съраунд", "bassboost" to "Усилен бас", "playlist" to "Плейлист", "view" to "Изглед", "action" to "Действие", "live" to "На живо", "bypass" to "Байпас", "cursor" to "Курсор", "page" to "Страница", "resolution" to "Разделителна способност",
    "zone" to "Зона", "active" to "Активен", "multi" to "Мулти", "group" to "Група", "hall" to "Зала", "level" to "Ниво", "end" to "Край", "execute" to "Изпълни", "ondemand" to "По заявка", "day" to "Ден", "week" to "Седмица", "space" to "Интервал", "add" to "Добави", "mix" to "Смеси", "offtimer" to "Таймер за изключване", "ontimer" to "Таймер за включване", "antenna" to "Антена", "ant" to "Антена", "air" to "Антена",
    "split" to "Раздели екрана", "library" to "Библиотека", "shift" to "Shift", "find" to "Намери", "phase" to "Фаза", "hour" to "Час", "minute" to "Минута", "monitor" to "Монитор", "speaker" to "Колони", "speakers" to "Колони", "panorama" to "Панорама", "call" to "Повикай", "review" to "Преглед", "lens" to "Обектив", "laser" to "Лазер", "projector" to "Проектор", "screen" to "Екран",
    "child lock" to "Детско заключване", "natural" to "Естествено", "strong" to "Силно", "weak" to "Слабо", "fast" to "Бързо", "direction" to "Посока", "humidity" to "Влажност", "sterilize" to "Стерилизирай", "wave" to "Вълна", "candle" to "Свещ", "rainbow" to "Дъга", "diy" to "Собствен", "color temp" to "Топлина на светлината", "beep" to "Звуков сигнал", "alarm" to "Аларма", "snooze" to "Дремка",
).mapKeys { (k, _) -> k.replace(" ", "") }

private val TAILED = Regex("^(\\D*?)[\\s_-]*(\\d{1,2}|\\+|-)$")

/** Надпис за бутон без позната функция: „NIGHT_MODE“ става „Нощен режим“, а непознатото остава четливо. */
fun prettyName(raw: String): String {
    fun word(x: String) = WORDS[x.lowercase().filter { it.isLetterOrDigit() }]
    TAILED.find(raw.trim())?.let { m -> word(m.groupValues[1])?.let { return it + " " + m.groupValues[2].replace("-", "−") } }
    word(raw)?.let { return it }
    val s = raw.replace('_', ' ').replace(Regex("\\s+"), " ").trim()
    if (s.length <= 4) return s
    return if (s.uppercase() == s || s.lowercase() == s) s.lowercase().replaceFirstChar { it.uppercase() } else s
}
