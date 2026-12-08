package com.example.ui.quotes

data class PeacefulQuote(
    val text: String,
    val attribution: String
)

object UpliftingQuotes {
    val items = listOf(
        PeacefulQuote(
            text = "\"Verily, with every hardship comes ease. Keep your heart calm and your steps purposeful.\"",
            attribution = "— Peaceful Reminder"
        ),
        PeacefulQuote(
            text = "\"A quiet mind sees clearly. Take one honest step today and trust the unfolding.\"",
            attribution = "— Daily Reflection"
        ),
        PeacefulQuote(
            text = "\"Gratitude turns what we have into enough, and turns ordinary moments into peace.\"",
            attribution = "— Daily Serenity"
        ),
        PeacefulQuote(
            text = "\"Gentle consistency beats rushed worry. Stay patient, stay kind, and keep moving forward.\"",
            attribution = "— Morning Light"
        ),
        PeacefulQuote(
            text = "\"Like a flowing river finding its way around stones, calm persistence softens every obstacle.\"",
            attribution = "— Nature Wisdom"
        ),
        PeacefulQuote(
            text = "\"Guard your gaze and your heart; peace grows effortlessly in clean, unhurried spaces.\"",
            attribution = "— Mindful Living"
        ),
        PeacefulQuote(
            text = "\"Every dawn brings fresh mercy and a clean page. Breathe deeply and begin with gratitude.\"",
            attribution = "— Dawn Note"
        ),
        PeacefulQuote(
            text = "\"True strength is serenity under pressure—steady as deep roots, gentle as falling leaves.\"",
            attribution = "— Quiet Strength"
        )
    )
}
