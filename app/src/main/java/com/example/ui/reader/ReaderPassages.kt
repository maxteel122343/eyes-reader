package com.example.ui.reader

data class ReaderPassage(
    val id: String,
    val title: String,
    val languageTag: String,
    val body: String,
) {
    val words: List<String> by lazy {
        body.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
    }
}

object ReaderPassages {
    val all: List<ReaderPassage> = listOf(
        ReaderPassage(
            id = "pt_foco",
            title = "Leitura Serena (PT)",
            languageTag = "PT",
            body = "A leitura atenta transforma cada palavra em uma ponte silenciosa entre pensamentos. " +
                "Quando o rosto relaxa em posição neutra, o olhar conduz o ritmo com naturalidade e precisão. " +
                "Um leve desvio intencional para a direita avança uma única palavra sem perder o fio da frase. " +
                "Para revisitar uma ideia, um gesto do lado esquerdo retorna exatamente uma etapa com total controle. " +
                "Assim, tecnologia discreta e conforto visual caminham juntos, respeitando sua privacidade em todo o processo.",
        ),
        ReaderPassage(
            id = "en_focus",
            title = "Calm Precision (EN)",
            languageTag = "EN",
            body = "Deep reading depends on steady rhythm and minimal friction between intention and attention. " +
                "By calibrating your neutral expression first, small natural variations remain quietly ignored. " +
                "Every deliberate right-side cue advances the highlight by exactly one word, while left-side cues step gently back. " +
                "Symmetric smiles and everyday blinks stay filtered out so your progress never jumps unexpectedly. " +
                "Everything runs locally in memory, keeping every frame strictly private on this device.",
        ),
    )
}
