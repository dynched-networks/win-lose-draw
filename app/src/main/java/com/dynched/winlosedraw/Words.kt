package com.dynched.winlosedraw

/** Difficulty levels for the word prompt. */
enum class Difficulty(val label: String) {
    EASY("Easy"),
    MEDIUM("Medium"),
    HARD("Hard")
}

/** Built-in word ideas for the prototype. */
object Words {

    private val easy = listOf(
        "Cat", "Dog", "House", "Sun", "Tree", "Fish", "Star", "Boat",
        "Ball", "Hat", "Cup", "Cake", "Apple", "Car", "Moon", "Flower",
        "Key", "Book", "Clock", "Chair", "Shoe", "Heart", "Cloud", "Egg"
    )

    private val medium = listOf(
        "Guitar", "Lighthouse", "Snowman", "Rocket", "Spider", "Castle",
        "Volcano", "Bicycle", "Umbrella", "Dolphin", "Microphone", "Cupcake",
        "Kangaroo", "Pirate ship", "Jellyfish", "Toothbrush", "Popcorn",
        "Penguin", "Robot", "Campfire", "Scarecrow", "Helicopter",
        "Treasure map", "Windmill"
    )

    private val hard = listOf(
        "Eiffel Tower", "Roller coaster", "Statue of Liberty", "Grand Canyon",
        "Lightning storm", "Jack-o'-lantern", "Orchestra", "Time machine",
        "Space station", "Hot air balloon", "Dracula", "Roller skates",
        "Chandelier", "Submarine", "Tornado", "Pyramid", "Earthquake",
        "Fireworks", "Puppet show", "Treadmill", "Sphinx", "Igloo",
        "Roller derby", "Mount Rushmore"
    )

    fun forDifficulty(difficulty: Difficulty): List<String> = when (difficulty) {
        Difficulty.EASY -> easy
        Difficulty.MEDIUM -> medium
        Difficulty.HARD -> hard
    }
}
