package com.lilyxm7.vitara

import kotlin.random.Random

/**
 * Motor de locución de radio estilo Burnout 3 (Crash FM / Vitara FM):
 * presenta cambios de rola con actitud de cabina y suelta frases/datos periódicos.
 */
object RadioDjEngine {

    private var lastIntroIdx = -1
    private var lastDropIdx = -1

    fun cleanTrackLabel(raw: String): String {
        return raw
            .replace(Regex("\\.(mp3|flac|wav|m4a|ogg)$", RegexOption.IGNORE_CASE), "")
            .replace(Regex("\\([^)]*\\)|\\[[^]]*]"), "")
            .replace('_', ' ')
            .replace(Regex("\\s+"), " ")
            .trim()
            .ifBlank { raw }
    }

    fun introForTrack(action: String, rawTitle: String, genre: String?): String {
        val title = cleanTrackLabel(rawTitle)
        if (action == "PAUSE") {
            val pauses = arrayOf(
                "Cortamos tantito la señal en Vitara FM. Música en pausa.",
                "Pausa en cabina, aquí seguimos al pendiente del camino.",
                "Silencio en el estéreo por un momento."
            )
            return pauses[Random.nextInt(pauses.size)]
        }
        if (action == "PREV") {
            val prevs = arrayOf(
                "¡Rebobinando la cinta! De vuelta en Vitara FM: $title.",
                "Esa estuvo tan buena que la regresamos: $title.",
                "Volvemos un paso atrás en el tablero con $title."
            )
            return prevs[Random.nextInt(prevs.size)]
        }

        val g = genre?.lowercase().orEmpty()
        val genrePool = when {
            g.contains("rock") || g.contains("metal") || g.contains("punk") -> listOf(
                "¡Puro poder en el asfalto! Suban las ventanas, suena $title.",
                "Subanle al rock en la Vitara, acaba de entrar $title.",
                "Modo Crash FM activado: guitarra y actitud con $title."
            )
            g.contains("elect") || g.contains("edm") || g.contains("house") || g.contains("techno") -> listOf(
                "¡Pulso electrónico en cabina! Esto es $title.",
                "Luces neón y puro beat en Vitara FM: $title.",
                "Acelerando frecuencias digitales con $title."
            )
            g.contains("hip") || g.contains("rap") || g.contains("trap") || g.contains("reggaet") || g.contains("urban") -> listOf(
                "Puro flow para el camino, sonando ahora: $title.",
                "Bajen tantito el vidrio que llegó $title.",
                "Ritmo pesado en la cabina de Vitara FM: $title."
            )
            g.contains("cumbia") || g.contains("salsa") || g.contains("banda") || g.contains("latin") || g.contains("pop") -> listOf(
                "¡Para quitar el estrés del tráfico! Esto es $title.",
                "Sabor directo al estéreo en Vitara FM: $title.",
                "Imposible ir serio con esta, ahí les va $title."
            )
            else -> emptyList()
        }

        val generalPool = listOf(
            "Estás escuchando Vitara FM. Siguiente en la lista: $title.",
            "Cambiamos de frecuencia en cabina, esto es $title.",
            "¡Písale con estilo! Arranca ahora $title.",
            "Directo desde tu Galaxy Ultra al estéreo: $title.",
            "Si el tráfico no avanza, al menos tenemos $title.",
            "No le bajes al volumen, acaba de entrar $title.",
            "La copiloto recomienda subirle tantito: suena $title.",
            "Seguimos rodando en Vitara FM con $title.",
            "Turno en cabina para $title. ¡A darle!",
            "Esta no falla en carretera: $title."
        )

        if (Random.nextFloat() < 0.45f) {
            val dbIntro = LilyScannerService.instance?.voiceDb?.randomRadioPhrase("INTRO")
            if (!dbIntro.isNullOrBlank()) {
                return dbIntro.replace("{title}", title)
            }
        }

        val fullPool = genrePool + generalPool
        var idx = Random.nextInt(fullPool.size)
        if (fullPool.size > 1 && idx == lastIntroIdx) {
            idx = (idx + 1) % fullPool.size
        }
        lastIntroIdx = idx
        return fullPool[idx]
    }

    fun pickRandomDjDrop(rawTitle: String, speedKmh: Int?, coolantC: Int?): String {
        val title = cleanTrackLabel(rawTitle)
        if (Random.nextFloat() < 0.45f) {
            val dbDrop = LilyScannerService.instance?.voiceDb?.randomRadioPhrase("DROP")
            if (!dbDrop.isNullOrBlank()) {
                return dbDrop.replace("{title}", title)
            }
        }
        val spd = speedKmh ?: 0
        val temp = coolantC ?: 0
        val drops = listOf(
            "Transmitiendo en vivo desde Vitara FM. Estás escuchando $title, ¡cuida el camino!",
            "Aquí Lily en los controles. Llevamos $spd kilómetros por hora y la música al tiro.",
            "Si alguien te pita atrás, tú tranquilo, súbele a $title y disfruta el viaje.",
            "Reporte de cabina: motor en ${if (temp > 0) "$temp grados" else "buen estado"} y cero ganas de apagar el estéreo.",
            "Estás en la frecuencia pirata de tu Vitara. Más música sin comerciales enseguida.",
            "Ojo con los baches y los topes allá afuera, aquí adentro seguimos con todo.",
            "¿A dónde vamos hoy? No importa el destino mientras suene buena música en cabina.",
            "Un saludo especial para el piloto de esta Suzuki Vitara. ¡Excelente selección con $title!",
            "Recuerda mantener la vista al frente, yo me encargo de la música y de vigilar la temperatura.",
            "Vitara FM al aire las veinticuatro horas, directo de tu bolsillo al tablero.",
            "Si el semáforo tarda, aprovecha para cantar el coro de $title.",
            "Conectados por Wi-Fi, sonando fuerte y cuidando cada grado del motor. ¡Seguimos!"
        )
        var idx = Random.nextInt(drops.size)
        if (drops.size > 1 && idx == lastDropIdx) {
            idx = (idx + 1) % drops.size
        }
        lastDropIdx = idx
        return drops[idx]
    }
}
