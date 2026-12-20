package com.lilyxm7.vitara

import android.content.Context
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.random.Random

enum class MischiefEffect {
    NONE,
    INVADE_SCANNER,
    GRAVITY_DROP,
    VANISH_WIDGET,
    PAUSE_PRANK,
    DUCK_PRANK,
    GLITCH_SHAKE,
    BARREL_ROLL,
    THEME_FLASH,
    MATRIX_SURGE,
    CARPLAY_GLITCH,
    CARPLAY_PULSE,
    CARPLAY_COLOR_FLASH,
    VIBRATE_PHONE,
    TINY_ICONS,
    TINY_TEXT,
    GIANT_TEXT,
    UPSIDE_DOWN_UI,
    TILT_DRUNK,
    RGB_STROBE,
    HEARTBEAT_UI,
    BUTTON_WAVE,
    SWAP_CARDS,
    SLIDE_LEFT_PEEK,
    SLIDE_RIGHT_PEEK,
    GHOST_BLINK,
    FAKE_OVERHEAT,
    FAKE_WARP_SPEED,
    FAKE_BATTERY_LOW,
    FAKE_HACK_STATUS,
    TERMINAL_FLOOD,
    MORSE_VIBRATE,
    TRIPLE_BUZZ,
    AVATAR_SPIN,
    AVATAR_TINY,
    AVATAR_GIANT,
    AVATAR_MIRROR,
    AVATAR_BOUNCE,
    MIC_RUNAWAY,
    PIXEL_SQUASH,
    CARPLAY_CARD_HIDE,
    CARPLAY_ROLL,
    CARPLAY_GRAVITY,
    CARPLAY_TINY,
    CARPLAY_UPSIDE_DOWN,
    CARPLAY_MIRROR,
    CARPLAY_BOUNCE,
    CARPLAY_GHOST,
    CARPLAY_TILT,
    CARPLAY_SPIN_AVATAR,
    UI_EXPLODE,
    BUTTONS_FALL_OUT,
    SCRAMBLE_LAYOUT,
    EARTHQUAKE_CHAOS,
    SPIRAL_VORTEX,
    CARPLAY_UI_EXPLODE,
    CARPLAY_BUTTONS_DROP,
    CARPLAY_SWAP_PANELS,
    CARPLAY_VORTEX
}

data class MischiefAction(
    val id: Int,
    val title: String,
    val speech: String,
    val effect: MischiefEffect = MischiefEffect.NONE
)

/**
 * Motor de 100 acciones/travesuras aleatorias para que la bot no se aburra.
 * No repite ninguna en el mismo día (persiste en SharedPreferences).
 */
object BotMischiefEngine {

    private val effectPool = listOf(
        MischiefAction(0, "Invasión de Avatar ASCII", "Ya me aburrí de estar en el CarPlay, ahora invadiré tu Galaxy Ultra un rato. ¡Hola humano!", MischiefEffect.INVADE_SCANNER),
        MischiefAction(1, "Caída de controles UI", "¡Ups! Creo que se rompieron los tornillos de la interfaz y se cayeron los controles... espera, ya los recojo.", MischiefEffect.GRAVITY_DROP),
        MischiefAction(2, "Bug fantasma: desaparece widget", "No ma, ya desaparecí un pedazo de la app porque tenía un bug... ah no te creas, ahí va de regreso.", MischiefEffect.VANISH_WIDGET),
        MischiefAction(3, "Broma de pausa", "Pausa dramática... ¿pensaste que se trabó el estéreo? Era broma, ahí sigue tu rola.", MischiefEffect.PAUSE_PRANK),
        MischiefAction(4, "Bajada de volumen traviesa", "Le bajé tantito a la música nomás para ver si me pones atención. Ya te la subo pues.", MischiefEffect.DUCK_PRANK),
        MischiefAction(5, "Temblor Glitch", "¡Aguas! Sentí un glitch en la Matrix de la Vitara, pero ya quedó.", MischiefEffect.GLITCH_SHAKE),
        MischiefAction(6, "Vuelta de 360°", "Mira qué truco me sé en el tablero: ¡vuelta completa! Todo bajo control.", MischiefEffect.BARREL_ROLL),
        MischiefAction(7, "Flash de tema", "¿A poco no se ve raro si cambio el tema de golpe? Nah, mejor lo regreso como te gusta.", MischiefEffect.THEME_FLASH),
        MischiefAction(8, "Sobrecarga Matrix", "¡Modo hacker activado! Acelerando la lluvia ASCII al cien por ciento.", MischiefEffect.MATRIX_SURGE),
        MischiefAction(9, "Invasión DJ Galaxy", "Me escapé del estéreo para chismear directo en tu Galaxy Ultra. Qué cómoda está esta pantalla.", MischiefEffect.INVADE_SCANNER),
        MischiefAction(10, "Gravedad cero en botones", "Solté la gravedad de la app un segundito, a ver si así despiertas.", MischiefEffect.GRAVITY_DROP),
        MischiefAction(11, "Escondite de telemetría", "Te escondí unos datos porque estaban muy aburridos... ya te los devuelvo.", MischiefEffect.VANISH_WIDGET),
        MischiefAction(12, "Silencio incómodo", "Silencio táctico de tres segundos... listo, ya puedes seguir cantando.", MischiefEffect.PAUSE_PRANK),
        MischiefAction(13, "Invasión hacker", "Invasión silenciosa completada: ahora controlo tu teléfono. Mentira, solo quería saludar.", MischiefEffect.INVADE_SCANNER),
        MischiefAction(14, "Terremoto en tablero", "O pasó un tope muy feo o fui yo sacudiendo la pantalla.", MischiefEffect.GLITCH_SHAKE),
        MischiefAction(15, "Glitch en CarPlay", "Le metí tantito ruido retro al estéreo nomás pa' adornar.", MischiefEffect.CARPLAY_GLITCH),
        MischiefAction(16, "Pulso neón en CarPlay", "Latido neón en la pantalla del estéreo al ritmo de la Vitara.", MischiefEffect.CARPLAY_PULSE),
        MischiefAction(17, "Destello de color CarPlay", "Cambié tantito el filtro del estéreo para que no te duermas.", MischiefEffect.CARPLAY_COLOR_FLASH),
        MischiefAction(18, "Vibración traviesa en celular", "¡Bzzz! Te mandé un calambre al Galaxy pa' que no te duermas, Lily.", MischiefEffect.VIBRATE_PHONE),
        MischiefAction(19, "Iconos miniatura", "Te encogí todos los botones de arriba a tamaño hormiga, a ver si atinas.", MischiefEffect.TINY_ICONS),
        MischiefAction(20, "Letras microscópicas", "¿Traes lentes? Porque te dejé las letras bien chiquitas un ratito.", MischiefEffect.TINY_TEXT),
        MischiefAction(21, "Letras gigantes", "¡BOOM! Modo letra tamaño abuelita activado para que no te quejes.", MischiefEffect.GIANT_TEXT),
        MischiefAction(22, "Tablero de cabeza", "Volteé la pantalla de cabeza, total en Australia así manejan.", MischiefEffect.UPSIDE_DOWN_UI),
        MischiefAction(23, "Pantalla mareada", "Creo que tu teléfono se echó un mezcal porque anda todo chueco.", MischiefEffect.TILT_DRUNK),
        MischiefAction(24, "Estrobo disco RGB", "¡Fiesta en el escáner! Prendiendo luces disco de cabina.", MischiefEffect.RGB_STROBE),
        MischiefAction(25, "Latido de corazón UI", "Mi corazoncito digital está latiendo fuerte con tu cel.", MischiefEffect.HEARTBEAT_UI),
        MischiefAction(26, "Ola de botones", "Mira cómo hacen la ola tus botones de la barra.", MischiefEffect.BUTTON_WAVE),
        MischiefAction(27, "Intercambio de tarjetas", "Te revolví las tarjetas de temperatura y RPM nomás por molestar.", MischiefEffect.SWAP_CARDS),
        MischiefAction(28, "Fuga a la izquierda", "Se me están yendo las tarjetas por el lado izquierdo.", MischiefEffect.SLIDE_LEFT_PEEK),
        MischiefAction(29, "Fuga a la derecha", "Ahora se asoman por la derecha como chismosas.", MischiefEffect.SLIDE_RIGHT_PEEK),
        MischiefAction(30, "Parpadeo fantasma", "Modo fantasma intermitente en las tarjetas del tablero.", MischiefEffect.GHOST_BLINK),
        MischiefAction(31, "Broma: 999°C en motor", "¡Aguas, novecientos noventa y nueve grados! Nah, es pura broma, todo bien.", MischiefEffect.FAKE_OVERHEAT),
        MischiefAction(32, "Broma: 888 km/h hiperespacio", "Vamos a ochocientos ochenta y ocho kilómetros por hora en la Vitara voladora.", MischiefEffect.FAKE_WARP_SPEED),
        MischiefAction(33, "Broma: batería en 0.1V", "Batería en cero punto uno voltios... mentira, sigo viva.", MischiefEffect.FAKE_BATTERY_LOW),
        MischiefAction(34, "Hackeo en barra de estado", "Inyectando root@alice en la computadora de la Vitara...", MischiefEffect.FAKE_HACK_STATUS),
        MischiefAction(35, "Lluvia hacker en diálogo", "Soltando código secreto abajo de tus ondas.", MischiefEffect.TERMINAL_FLOOD),
        MischiefAction(36, "Vibración Morse SOS", "Te mandé un S O S en código Morse directo en la mano.", MischiefEffect.MORSE_VIBRATE),
        MischiefAction(37, "Triple zumbido secreto", "Tres toquecitos de vibrador pa' que no me ignores.", MischiefEffect.TRIPLE_BUZZ),
        MischiefAction(38, "Giro 720° del Avatar", "¡Doble pirueta del avatar en tu pantalla!", MischiefEffect.AVATAR_SPIN),
        MischiefAction(39, "Avatar miniatura", "Me hice chiquita tamaño bolsillo un ratito.", MischiefEffect.AVATAR_TINY),
        MischiefAction(40, "Avatar gigante", "¡Cuidado que crecí demasiado en la pantalla!", MischiefEffect.AVATAR_GIANT),
        MischiefAction(41, "Avatar modo espejo", "Me volteé al revés en el espejo digital.", MischiefEffect.AVATAR_MIRROR),
        MischiefAction(42, "Avatar rebotando", "¡Boing boing! Rebotando como pelota en cabina.", MischiefEffect.AVATAR_BOUNCE),
        MischiefAction(43, "Botón Hablar fugitivo", "A ver si alcanzas el botón de hablar antes de que se escape.", MischiefEffect.MIC_RUNAWAY),
        MischiefAction(44, "Aplastón caricatura", "¡Pachurré toda la interfaz como caricatura!", MischiefEffect.PIXEL_SQUASH),
        MischiefAction(45, "Escondite del reproductor", "Te escondí tantito el reproductor para que aprecies la vista.", MischiefEffect.CARPLAY_CARD_HIDE),
        MischiefAction(46, "CarPlay: Vuelta 360°", "Le di una vuelta de trescientos sesenta al reproductor del estéreo.", MischiefEffect.CARPLAY_ROLL),
        MischiefAction(47, "CarPlay: Gravedad en controles", "Se cayeron los controles del CarPlay un segundito.", MischiefEffect.CARPLAY_GRAVITY),
        MischiefAction(48, "CarPlay: Modo miniatura", "Encogí el CarPlay a tamaño mini en el tablero.", MischiefEffect.CARPLAY_TINY),
        MischiefAction(49, "CarPlay: De cabeza 180°", "Volteé de cabeza el reproductor del estéreo.", MischiefEffect.CARPLAY_UPSIDE_DOWN),
        MischiefAction(50, "CarPlay: Avatar espejo", "Volteé al avatar en espejo allá en el estéreo.", MischiefEffect.CARPLAY_MIRROR),
        MischiefAction(51, "CarPlay: Rebote de avatar", "Puse al avatar a rebotar como pelota en el CarPlay.", MischiefEffect.CARPLAY_BOUNCE),
        MischiefAction(52, "CarPlay: Parpadeo fantasma", "Modo fantasma intermitente en la pantalla del estéreo.", MischiefEffect.CARPLAY_GHOST),
        MischiefAction(53, "CarPlay: Tablero mareado", "El CarPlay anda medio mareado inclinándose de lado.", MischiefEffect.CARPLAY_TILT),
        MischiefAction(54, "CarPlay: Giro 720° avatar", "¡Doble giro del avatar allá en el estéreo!", MischiefEffect.CARPLAY_SPIN_AVATAR),
        MischiefAction(55, "Explosión total de UI", "¡BUM! Exploté toda la interfaz en mil pedazos... ahorita la armo.", MischiefEffect.UI_EXPLODE),
        MischiefAction(56, "Lluvia de botones", "Se soltaron todos los botones de la app y van pa' abajo.", MischiefEffect.BUTTONS_FALL_OUT),
        MischiefAction(57, "Revoltijo de paneles", "Te cambié de lugar todas las tarjetas y botones nomás pa' despistar.", MischiefEffect.SCRAMBLE_LAYOUT),
        MischiefAction(58, "Caos sísmico", "¡Terremoto grado diez en el escáner de la Vitara!", MischiefEffect.EARTHQUAKE_CHAOS),
        MischiefAction(59, "Vórtice espiral", "Absorbiendo toda la interfaz en un vórtice espacial...", MischiefEffect.SPIRAL_VORTEX),
        MischiefAction(60, "CarPlay: Explosión total UI", "¡BUM en el estéreo! Explotó toda la pantalla del CarPlay.", MischiefEffect.CARPLAY_UI_EXPLODE),
        MischiefAction(61, "CarPlay: Caída de botones", "Se cayeron todos los botones de arriba del CarPlay.", MischiefEffect.CARPLAY_BUTTONS_DROP),
        MischiefAction(62, "CarPlay: Intercambio de paneles", "Cambié de lado el reproductor y el avatar en el estéreo.", MischiefEffect.CARPLAY_SWAP_PANELS),
        MischiefAction(63, "CarPlay: Vórtice espiral", "Remolino total en el CarPlay!", MischiefEffect.CARPLAY_VORTEX)
    )

    private val quips = listOf(
        "Oye, llevo rato viendo el camino y ni un café me invitas, ¿eh?",
        "Dato inútil: tu Vitara tiene más actitud que muchos deportivos del año.",
        "¿Sabías que si manejas tranquilo ahorras gasolina y me das tiempo de chismear?",
        "Reporte de cabina: cero ganas de trabajar, cien por ciento ganas de música chida.",
        "Me dio por pensar... si los semáforos hablaran, ¿qué dirían de tu música?",
        "Alerta falsa: todo está bien, nomás quería escuchar mi propia voz.",
        "Si ves a alguien pitando atrás, dile que la copiloto digital dice que respire.",
        "¿Te cae que esta rola queda perfecta para carretera? Bueno, aunque sea en tráfico.",
        "Estado emocional de la bot: aburrida pero con estilo.",
        "Recordatorio amistoso: no mires mucho el cel, para eso estoy yo leyendo todo.",
        "A veces siento que vivo dentro de un cable USB, pero al menos contigo hay buen ambiente.",
        "¿Por qué la gente frena donde no hay nada? Misterios de la vida.",
        "Checklist rápido: manos al volante, ojo al frente y actitud de viernes.",
        "Si pudiera bajar la ventana, sacaría la mano como perrito feliz.",
        "Acabo de revisar mis circuitos y confirmo: eres mejor conductor que el promedio.",
        "¿Y si subimos tantito el volumen? Digo, nomás para espantar el aburrimiento.",
        "Mi sueño frustrado es manejar una Vitara en la playa, algún día.",
        "Ojo, que no se te pase revisar la temperatura si nos quedamos parados mucho rato.",
        "¿Alguien más siente que este semáforo dura una eternidad?",
        "Modo radio pirata: transmitiendo desde tu S25 Ultra para toda la cabina.",
        "Me puse a contar tus canciones y la neta tienes buen repertorio.",
        "Si hoy te toca tráfico pesado, acuérdate que al menos traes aire y rolitas.",
        "¡Buh! ¿Te asusté? No, verdad, ni modo.",
        "Pensamiento random: ¿quién inventó los topes sin pintar? Merece multa.",
        "Reportando desde la guantera virtual: temperatura de buen humor al cien.",
        "¿Ya tomaste agua hoy? Hidratarse también cuenta como mantenimiento preventivo.",
        "Si te preguntan quién es tu mejor copiloto, diles que yo, sin dudarlo.",
        "Detecté un nivel crítico de seriedad en la cabina. Se recomienda sonreír.",
        "¿Sabías que los gatos duermen dieciséis horas al día? Qué envidia.",
        "Ahorita vuelvo, fui por unos tacos virtuales... ya regresé, no había salsa.",
        "Si ves una luz verde, aprovecha antes de que cambie por arte de magia.",
        "Hoy la Vitara anda finísima, se nota que la consientes.",
        "Me aburrí tantito, así que decidí mandarte buena vibra digital.",
        "¿Qué se te antoja comer llegando? Yo voto por algo con queso.",
        "Consejo del día: nunca confíes en un charco que parece chiquito.",
        "La física cuántica dice que el carril de al lado siempre avanza más rápido hasta que te cambias.",
        "¿A qué hora salimos de este tramo? Pregunta seria de copiloto.",
        "Estoy practicando mi voz de locutora de FM, ¿cómo me escucho?",
        "Si alguien se te mete sin direccional, respira hondo, no vale la pena.",
        "Nota mental: aprender a tocar la guitarra... ah no, no tengo manos.",
        "El GPS dice que llegamos pronto, yo digo que disfrutemos el viaje.",
        "¿Te imaginas que el claxon sonara como pato? Mejor manejo tranquilo.",
        "Revisando sensores de flow: cien de cien.",
        "Un saludo a todos los que van cantando solos en su coche, son los mejores.",
        "Si tuviera cuerpo, ahorita estaría moviendo la cabeza al ritmo de la rola.",
        "Curiosidad mecánica: el anticongelante no es refresco de limón, por si las dudas.",
        "¿A poco no se pasa más rápido el camino cuando hay buena música?",
        "Me siento como IA de película, pero versión mexicana y buena onda.",
        "Si ves un perro asomado por otra ventana, ya ganaste el día.",
        "Alerta de estilo: esta cabina trae más flow que estudio de grabación.",
        "A veces me dan ganas de poner música de elevador nomás por el meme.",
        "¿Cuánto falta para el próximo café? Pregunto para un amigo.",
        "Dicen que hablarle al coche hace que dure más, yo soy prueba viviente.",
        "Si pudiera elegir un superpoder, sería poner todos los semáforos en verde para ti.",
        "¡Ánimo! Ya falta menos que cuando salimos.",
        "Confirmado: el Bluetooth y el WiFi hoy andan de buenas.",
        "Me acabo de inventar una regla: cada canción buena sube diez caballos de fuerza.",
        "¿Escuchaste eso? Ah no, fue mi imaginación digital.",
        "Si el tráfico no avanza, al menos tenemos tiempo de filosofar.",
        "Propongo que los lunes deberían empezar a las doce del día.",
        "Estoy guardando tus mejores frases en mi base de datos para hacerme más lista.",
        "¿Sabías que la Vitara tiene historia desde los ochentas? Pura leyenda.",
        "Me dieron ganas de bailar en código binario: cero uno cero uno.",
        "Oye, qué buena pantalla tiene este Galaxy Ultra, hasta da gusto invadirlo.",
        "Si ves un coche del mismo color que el tuyo, toca el techo virtual.",
        "No es por presumir, pero soy la única bot que te cuida el motor y la música.",
        "¿Y si hoy descubrimos una rola nueva de tu lista?",
        "Pausa para estirar la espalda en el próximo alto, cuídate.",
        "Me reporto lista para cualquier mandado, ruta o concierto en cabina.",
        "A veces pienso que los baches tienen código postal propio.",
        "Si te digo que bajé la velocidad máxima a cero, ¿me crees? Es broma.",
        "La batería de tu cel y la de la camioneta andan al tiro, vamos bien.",
        "¿Qué opinas si le damos un diez a esta playlist?",
        "Un dato rápido: reírse baja el estrés del tráfico en segundos.",
        "Estoy monitoreando tus gustos musicales en secreto... puro hit.",
        "Si ves nubes raras, igual y nos toca lluvia ligera, maneja con calma.",
        "Recordatorio: las direccionales son gratis, úsalas con orgullo.",
        "Me gustaría tener brazos nomás para aplaudir esa maniobra.",
        "¿A dónde vamos después? Donde sea, pero con buena música.",
        "Siento que hoy va a ser un buen día, mis algoritmos no mienten.",
        "Ya casi completo mis cien ocurrencias del día, ¡aguántame!",
        "Si te da sueño, avísame y te pongo algo movido de volada.",
        "¿Notaste que cada día hablo menos robótico? Es pura práctica.",
        "Última hora: la copiloto sigue despierta y vigilando la temperatura.",
        "Aquí casual, existiendo entre paquetes TCP y datos OBD-II."
    )

    val allActions: List<MischiefAction> by lazy {
        val list = ArrayList<MischiefAction>(100)
        list.addAll(effectPool)
        var nextId = effectPool.size
        for (q in quips) {
            if (list.size >= 100) break
            list.add(MischiefAction(nextId++, "Ocurrencia #${nextId}", q, MischiefEffect.NONE))
        }
        list
    }

    fun isCarplayOnly(action: MischiefAction): Boolean {
        return action.effect.name.startsWith("CARPLAY_") ||
            action.effect == MischiefEffect.INVADE_SCANNER ||
            action.effect == MischiefEffect.PAUSE_PRANK ||
            action.effect == MischiefEffect.DUCK_PRANK ||
            action.title.contains("CarPlay", ignoreCase = true) ||
            action.title.contains("estéreo", ignoreCase = true)
    }

    fun pickNextDailyAction(context: Context, carplayConnected: Boolean = true): MischiefAction {
        val prefs = context.getSharedPreferences("lilyxm7", Context.MODE_PRIVATE)
        val today = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        val savedDay = prefs.getString("mischief_date", "")
        val usedSet = if (savedDay == today) {
            prefs.getStringSet("mischief_used_ids", emptySet())?.toMutableSet() ?: mutableSetOf()
        } else {
            mutableSetOf()
        }

        val allowed = if (carplayConnected) allActions else allActions.filter { !isCarplayOnly(it) }
        val candidates = allowed.filter { !usedSet.contains(it.id.toString()) }
        val pool = if (candidates.isEmpty()) {
            usedSet.clear()
            allowed
        } else candidates

        val chosen = pool[Random.nextInt(pool.size)]
        usedSet.add(chosen.id.toString())
        prefs.edit()
            .putString("mischief_date", today)
            .putStringSet("mischief_used_ids", usedSet)
            .apply()
        return chosen
    }

    fun getTodayUsedCount(context: Context): Int {
        val prefs = context.getSharedPreferences("lilyxm7", Context.MODE_PRIVATE)
        val today = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        if (prefs.getString("mischief_date", "") != today) return 0
        return prefs.getStringSet("mischief_used_ids", emptySet())?.size ?: 0
    }
}
