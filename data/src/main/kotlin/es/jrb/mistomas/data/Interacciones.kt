package es.jrb.mistomas.data

import java.text.Normalizer

/**
 * Avisos orientativos al dar de alta. Lista corta y local a propósito: sólo combinaciones muy conocidas.
 * Nunca bloquea y nunca dice que algo sea seguro.
 */
object Interacciones {
    private val GRUPOS: Map<String, Set<String>> = mapOf(
        "antiinflamatorio" to setOf("ibuprofeno", "naproxeno", "diclofenaco", "dexketoprofeno", "ketoprofeno", "enantyum", "voltaren", "neobrufen", "espidifen", "celecoxib", "etoricoxib", "meloxicam", "indometacina", "aceclofenaco"),
        "aspirina" to setOf("aspirina", "adiro", "acetilsalicilico", "tromalyt"),
        "anticoagulante" to setOf("acenocumarol", "sintrom", "warfarina", "aldocumar", "apixaban", "eliquis", "rivaroxaban", "xarelto", "dabigatran", "pradaxa", "edoxaban", "lixiana"),
        "tranquilizante" to setOf("lorazepam", "orfidal", "alprazolam", "trankimazin", "diazepam", "valium", "bromazepam", "lexatin", "lormetazepam", "noctamid", "clonazepam", "rivotril", "zolpidem", "stilnox"),
        "opioide" to setOf("tramadol", "adolonta", "zaldiar", "codeina", "morfina", "fentanilo", "oxicodona", "tapentadol", "buprenorfina"),
        "tensión (IECA/ARA)" to setOf("enalapril", "ramipril", "lisinopril", "captopril", "perindopril", "losartan", "valsartan", "candesartan", "irbesartan", "telmisartan", "olmesartan"),
        "ahorrador de potasio" to setOf("espironolactona", "aldactone", "eplerenona", "amilorida"),
        "antidepresivo (ISRS)" to setOf("sertralina", "fluoxetina", "paroxetina", "citalopram", "escitalopram", "fluvoxamina"),
        "colesterol (estatina)" to setOf("simvastatina", "atorvastatina", "lovastatina", "pravastatina", "rosuvastatina"),
        "paracetamol" to setOf("paracetamol", "gelocatil", "termalgin", "efferalgan", "zaldiar", "frenadol"),
        "digoxina" to setOf("digoxina"),
        "antibiótico (macrólido)" to setOf("claritromicina", "eritromicina"),
    )
    /** Grupos en los que tomar dos a la vez ya merece aviso. */
    private val NO_REPETIR = setOf("antiinflamatorio", "anticoagulante", "tranquilizante", "opioide", "paracetamol", "tensión (IECA/ARA)", "antidepresivo (ISRS)", "colesterol (estatina)", "aspirina")
    private val PAREJAS = listOf(
        Triple("anticoagulante", "antiinflamatorio", "aumentan el riesgo de sangrado"),
        Triple("anticoagulante", "aspirina", "aumentan el riesgo de sangrado"),
        Triple("aspirina", "antiinflamatorio", "aumentan el riesgo de sangrado y de daño de estómago"),
        Triple("antidepresivo (ISRS)", "antiinflamatorio", "aumentan el riesgo de sangrado"),
        Triple("antidepresivo (ISRS)", "anticoagulante", "aumentan el riesgo de sangrado"),
        Triple("tranquilizante", "opioide", "dan mucho sueño y pueden dificultar la respiración"),
        Triple("antidepresivo (ISRS)", "opioide", "pueden dar nerviosismo, temblor o fiebre con algunos de estos medicamentos"),
        Triple("tensión (IECA/ARA)", "ahorrador de potasio", "pueden subir el potasio"),
        Triple("tensión (IECA/ARA)", "antiinflamatorio", "pueden dañar el riñón y subir la tensión"),
        Triple("colesterol (estatina)", "antibiótico (macrólido)", "pueden dañar los músculos"),
        Triple("digoxina", "antibiótico (macrólido)", "pueden subir demasiado la digoxina"),
    )

    private fun normal(s: String) = Normalizer.normalize(s.lowercase(), Normalizer.Form.NFD).replace(Regex("\\p{Mn}"), "")
    private fun palabras(m: Medicamento) = normal("${m.nombre} ${m.principioActivo}").split(Regex("[^a-z]+")).filter { it.length > 3 }.toSet()
    private fun grupos(p: Set<String>) = GRUPOS.filterValues { g -> g.any { it in p } }.keys

    fun revisar(nuevo: Medicamento, otros: List<Medicamento>): List<String> {
        val pn = palabras(nuevo)
        val gn = grupos(pn)
        return otros.filter { it.id != nuevo.id && !it.archivado }.mapNotNull { o ->
            val po = palabras(o)
            val go = grupos(po)
            val pareja = PAREJAS.firstOrNull { (a, b, _) -> (a in gn && b in go) || (b in gn && a in go) }
            val repetido = gn.intersect(go).firstOrNull { it in NO_REPETIR }
            val mismoActivo = nuevo.principioActivo.isNotBlank() && normal(nuevo.principioActivo).trim() == normal(o.principioActivo).trim()
            val mismoNombre = nuevo.nombre.isNotBlank() && normal(nuevo.nombre).trim() == normal(o.nombre).trim()
            when {
                mismoNombre || mismoActivo -> "Ya tiene apuntada «${o.nombre}», que parece la misma medicina."
                pareja != null -> "Con «${o.nombre}»: juntas ${pareja.third}."
                repetido != null -> "«${o.nombre}» es del mismo tipo: $repetido."
                else -> null
            }
        }
    }
}
