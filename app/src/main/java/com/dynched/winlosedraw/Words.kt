package com.dynched.winlosedraw

import java.util.ArrayDeque
import kotlin.random.Random

/** Difficulty levels for the word prompt. */
enum class Difficulty(val label: String) {
    EASY("Easy"),
    MEDIUM("Medium"),
    HARD("Hard")
}

/** Built-in word ideas, grouped by difficulty. */
object Words {

    private val easyBase = listOf(
        // Animals
        "Cat", "Dog", "Fish", "Bird", "Duck", "Cow", "Pig", "Sheep",
        "Horse", "Rabbit", "Mouse", "Bear", "Frog", "Bee", "Snail", "Turtle",
        "Snake", "Lion", "Tiger", "Elephant", "Monkey", "Owl", "Bat", "Crab",
        "Whale", "Shark", "Octopus", "Starfish", "Fox", "Deer", "Squirrel",
        "Hedgehog", "Koala", "Panda", "Giraffe", "Zebra", "Camel", "Goat",
        "Chicken", "Rooster", "Ladybug", "Butterfly", "Caterpillar", "Worm", "Ant",
        // Nature
        "Sun", "Moon", "Star", "Cloud", "Rain", "Snow", "Tree", "Flower",
        "Leaf", "Grass", "Mountain", "River", "Lake", "Sea", "Wave", "Island",
        "Rock", "Sand", "Fire", "Rainbow", "Snowflake", "Mushroom", "Cactus",
        "Rose", "Tulip", "Acorn", "Pine", "Bush", "Hill", "Pond", "Beach",
        "Palm tree", "Sunrise", "Sunset", "Puddle", "Icicle", "Log", "Branch",
        "Seed", "Petal",
        // Food
        "Apple", "Banana", "Orange", "Pear", "Grapes", "Cherry", "Strawberry",
        "Watermelon", "Lemon", "Peach", "Carrot", "Corn", "Potato", "Tomato",
        "Bread", "Cheese", "Egg", "Cake", "Cookie", "Donut", "Ice cream",
        "Pizza", "Burger", "Hot dog", "Sandwich", "Pancake", "Candy", "Lollipop",
        "Chocolate", "Soup", "Salad", "Rice", "Noodles", "Pretzel", "Pie",
        "Muffin", "Milk", "Juice", "Coffee", "Tea", "Honey", "Taco", "Fries",
        "Toast", "Butter", "Jam", "Popsicle", "Cracker", "Cereal", "Peanut",
        // Home and objects
        "House", "Chair", "Table", "Bed", "Door", "Window", "Key", "Book",
        "Clock", "Lamp", "Candle", "Cup", "Plate", "Spoon", "Fork", "Knife",
        "Bowl", "Pot", "Pan", "Kettle", "Bottle", "Mug", "Pillow", "Blanket",
        "Towel", "Soap", "Brush", "Comb", "Mirror", "Broom", "Bucket", "Basket",
        "Box", "Bag", "Backpack", "Hat", "Shoe", "Sock", "Shirt",
        "Pants", "Dress", "Coat", "Scarf", "Glove", "Belt", "Ring", "Watch",
        "Necklace", "Crown", "Glasses", "Button", "Wallet", "Phone", "Camera",
        "Drum", "Bell", "Ball", "Balloon", "Kite", "Doll", "Puzzle", "Dice",
        "Marble", "Swing", "Slide", "Ladder", "Fence", "Gate", "Stairs", "Roof",
        "Chimney", "Mailbox", "Tent", "Barn", "Bridge", "Road", "Bench", "Flag",
        "Map", "Magnet", "Rope", "Chain", "Net", "Hook", "Feather", "Shell",
        "Bone", "Nest", "Web", "Glass", "Straw", "Apron", "Boot", "Sandal",
        "Zipper", "Needle", "Thread", "Spool", "Yarn", "Crayon", "Pencil",
        "Eraser", "Ruler", "Paper", "Envelope", "Stamp", "Teapot", "Jar", "Lid",
        "Sponge", "Mop", "Tape",
        // Vehicles
        "Car", "Boat", "Bus", "Truck", "Train", "Plane", "Bike", "Ship",
        "Van", "Taxi", "Sled", "Wheel", "Anchor", "Tractor", "Wagon", "Canoe",
        "Raft", "Helmet", "Tire", "Sail",
        // Body and other
        "Heart", "Hand", "Foot", "Eye", "Ear", "Nose", "Mouth", "Hair",
        "Tooth", "Arm", "Leg", "Thumb", "Knee", "Finger", "Skull", "Smile",
        "Music note", "Bubble"
    )

    private val mediumBase = listOf(
        // Animals
        "Spider", "Penguin", "Dolphin", "Jellyfish", "Kangaroo", "Parrot",
        "Flamingo", "Peacock", "Rhino", "Hippo", "Crocodile", "Cheetah",
        "Gorilla", "Chimpanzee", "Polar bear", "Raccoon", "Skunk", "Porcupine",
        "Armadillo", "Ostrich", "Pelican", "Toucan", "Swan", "Turkey", "Llama",
        "Moose", "Walrus", "Lobster", "Shrimp", "Pigeon", "Crow", "Eagle",
        "Woodpecker", "Hummingbird", "Chameleon", "Iguana", "Scorpion", "Beetle",
        "Moth", "Firefly", "Grasshopper", "Mantis", "Piranha", "Stingray",
        "Seahorse", "Clownfish", "Otter", "Badger", "Beaver", "Ferret",
        "Meerkat", "Platypus", "Narwhal", "Pufferfish", "Swordfish", "Eel",
        // Objects, instruments and machines
        "Guitar", "Lighthouse", "Rocket", "Castle", "Bicycle", "Umbrella",
        "Microphone", "Cupcake", "Pirate ship", "Toothbrush", "Popcorn", "Robot",
        "Scarecrow", "Helicopter", "Treasure map", "Windmill", "Snowman", "Volcano",
        "Campfire",
        "Violin", "Piano", "Trumpet", "Flute", "Harp", "Saxophone", "Accordion",
        "Banjo", "Cello", "Xylophone", "Trombone", "Headphones", "Speaker",
        "Telescope", "Microscope", "Binoculars", "Hourglass", "Globe", "Compass",
        "Typewriter", "Sewing machine", "Washing machine", "Vacuum cleaner",
        "Toaster", "Blender", "Microwave", "Refrigerator", "Ceiling fan",
        "Hairdryer", "Toothpaste", "Perfume", "Lipstick", "Paintbrush", "Easel",
        "Palette", "Scissors", "Stapler", "Paper clip", "Calculator", "Keyboard",
        "Laptop", "Monitor", "Joystick", "Remote control", "Light bulb",
        "Flashlight", "Lantern", "Padlock", "Toolbox", "Hammer", "Screwdriver",
        "Wrench", "Saw", "Drill", "Axe", "Shovel", "Rake", "Wheelbarrow",
        "Lawnmower", "Trampoline", "Merry-go-round", "Seesaw", "Sandbox",
        "Skateboard", "Watering can", "Birdhouse", "Doghouse", "Treehouse",
        "Greenhouse", "Fountain", "Water tower", "Radio tower", "Satellite dish",
        "Weather vane",
        // Vehicles and places
        "Motorcycle", "Scooter", "Unicycle", "Fire truck", "Garbage truck",
        "Ice cream truck", "Race car", "Monster truck", "School bus", "Ferry",
        "Tugboat", "Bulldozer", "Excavator", "Crane", "Forklift", "Ambulance",
        "Police car", "Ferris wheel", "Bouncy castle", "Food truck",
        "Lemonade stand", "Playground", "Swimming pool", "Tea party",
        "Birthday party",
        // Food
        "Spaghetti", "Lasagna", "Burrito", "Sushi", "Ramen", "Omelette",
        "Waffle", "Bagel", "Croissant", "Baguette", "Fruit bowl", "Birthday cake",
        "Cheeseburger", "Sundae", "Milkshake", "Lemonade", "Nachos", "Dumpling",
        "Spring roll", "Roast chicken", "Corn dog", "Chicken nuggets",
        "Mac and cheese", "Grilled cheese", "Pumpkin pie", "Apple pie",
        "Cotton candy", "Candy cane", "Caramel apple", "Gingerbread man",
        "Fortune cookie",
        // Toys and games
        "Hopscotch", "Jump rope", "Hula hoop", "Pogo stick", "Piggy bank",
        "Snow globe", "Music box", "Jack-in-the-box", "Toy train", "Chess board",
        "Dominoes", "Bowling pins", "Dart board", "Pool table", "Arcade machine",
        "Jukebox", "Vending machine", "Pinball machine", "Gumball machine"
    )

    private val hardBase = listOf(
        // Famous places and big things
        "Eiffel Tower", "Statue of Liberty", "Grand Canyon", "Mount Rushmore",
        "Pyramid", "Sphinx", "Igloo", "Taj Mahal", "Great Wall of China",
        "Big Ben", "Tower Bridge", "Golden Gate Bridge", "Leaning Tower of Pisa",
        "Colosseum", "Niagara Falls", "Mount Everest", "Times Square",
        "Empire State Building", "Sydney Opera House", "Machu Picchu",
        "Stonehenge", "Space Needle", "Hollywood sign", "Venice canal",
        "Sahara desert", "Amazon rainforest", "North Pole", "Atlantis",
        "Bermuda Triangle", "Area 51", "Ghost town", "Haunted house",
        "Escape room", "Maze", "Obstacle course", "Volcano eruption", "Avalanche",
        "Meteor shower", "Solar eclipse", "Lunar eclipse", "Aurora borealis",
        "Milky Way", "Black hole", "Big Bang", "Floating island", "Secret base",
        // Weather, shows and machines
        "Lightning storm", "Tornado", "Earthquake", "Fireworks", "Roller coaster",
        "Jack-o'-lantern", "Orchestra", "Time machine", "Space station",
        "Hot air balloon", "Chandelier", "Submarine", "Puppet show", "Treadmill",
        "Roller derby", "Roller skates",
        // People and characters
        "Dracula", "Firefighter", "Astronaut", "Chef", "Doctor", "Dentist",
        "Teacher", "Farmer", "Police officer", "Mail carrier", "Hairdresser",
        "Plumber", "Electrician", "Carpenter", "Mechanic", "Pilot", "Sailor",
        "Soldier", "Detective", "Magician", "Clown", "Juggler", "Acrobat",
        "Tightrope walker", "Lifeguard", "Park ranger", "Zookeeper",
        "Veterinarian", "Librarian", "Scientist", "Inventor", "Explorer",
        "Archaeologist", "Photographer", "Sculptor", "Dancer", "Singer",
        "Conductor", "Referee", "Race car driver", "Stunt double", "Secret agent",
        "Superhero", "Wizard", "Witch", "Knight", "King", "Queen", "Ninja",
        "Samurai", "Viking", "Caveman", "Mummy", "Zombie", "Werewolf", "Ghost",
        "Alien", "Cyclops", "Dragon", "Unicorn", "Mermaid", "Fairy", "Genie",
        "Troll", "Centaur", "Phoenix", "Mad scientist", "Fortune teller",
        "Lion tamer", "Snake charmer", "Opera singer", "Street musician",
        "Tour guide", "Flight attendant", "Ship captain", "Deep-sea diver",
        "Storm chaser", "Tattoo artist", "Ice sculptor", "Cake decorator",
        "Sandcastle builder",
        // Events and actions
        "Scavenger hunt", "Treasure hunt", "Pillow fight", "Snowball fight",
        "Water balloon fight", "Tug of war", "Relay race", "High jump",
        "Pole vault", "Figure skating", "Ice hockey", "Ski jump", "Surfing",
        "Skydiving", "Bungee jumping", "Rock climbing", "White-water rafting",
        "Scuba diving", "Snorkeling", "Horseback riding", "Bull riding",
        "Demolition derby", "Monster truck show", "Circus", "Parade", "Carnival",
        "Picnic", "Barbecue", "Camping trip", "Road trip", "Hide and seek",
        "Musical chairs", "Karaoke night", "Movie night", "Slumber party",
        "Food fight", "April Fools' prank", "Surprise party", "Wedding",
        "Graduation", "Job interview", "First day of school", "Pop quiz",
        "Science fair", "Spelling bee", "Talent show", "School play",
        "Field trip", "Snow day", "Summer vacation", "Spring break",
        "Movie premiere", "Backstage", "Curtain call", "Standing ovation",
        "Stage fright", "Plot twist", "Cliffhanger", "Happy ending",
        "Once upon a time", "The end", "To be continued", "Traffic jam",
        "Rush hour", "Lost luggage", "Jet lag", "Baggage claim", "Honeymoon",
        "Family reunion", "Spring cleaning", "Countdown", "Time capsule",
        "Bucket list",
        // Sayings and word pictures
        "Piece of cake", "Break a leg", "Hit the books", "Hold your horses",
        "Let the cat out of the bag", "Raining cats and dogs",
        "Once in a blue moon", "When pigs fly", "Cost an arm and a leg",
        "Butterflies in my stomach", "Cold turkey", "Couch potato",
        "Two left feet", "Head in the clouds", "Fish out of water",
        "Crocodile tears", "Brainstorm", "Pull someone's leg", "Break the ice",
        "On top of the world", "Under the weather", "Needle in a haystack",
        "Barking up the wrong tree", "Early bird gets the worm",
        "Every cloud has a silver lining", "Let sleeping dogs lie",
        "Bull in a china shop", "Out of the frying pan",
        "The ball is in your court", "Time flies", "Two peas in a pod",
        "Walking on eggshells", "Practice makes perfect", "Sweet tooth",
        "Night owl", "Bookworm", "Cabin fever", "Deja vu", "Brain freeze",
        "Cold feet", "Writer's block", "Jack of all trades",
        "Penny for your thoughts", "Cat nap", "Copycat", "Dark horse",
        "Hot potato", "Lucky duck", "Night shift", "Odd one out",
        // Ideas and inventions
        "Time travel", "Parallel universe", "Alien invasion", "UFO sighting",
        "Moon landing", "Mars rover", "Zombie apocalypse", "Robot uprising",
        "Virtual reality", "Video call", "Selfie", "Social media", "Viral video",
        "Climate change", "Global warming", "Solar power", "Wind farm",
        "Assembly line", "Chain reaction", "Domino effect", "House of cards",
        "Gold rush", "Space race", "Gold medal", "World record", "Electric car",
        "Driverless car", "Teleportation", "Mind reading", "Invisibility cloak",
        "Fountain of youth", "Trojan horse", "Easter egg hunt", "Groundhog day",
        "New Year's resolution"
    )

    // Each pool is split across several files. Keep the order and drop any
    // idea that appears twice so the deck never deals the same idea twice.
    private val easy = (easyBase + easyWordsA + easyWordsB).distinctBy { it.lowercase() }
    private val medium = (mediumBase + mediumWordsA + mediumWordsB).distinctBy { it.lowercase() }
    private val hard = (hardBase + hardWordsA + hardWordsB).distinctBy { it.lowercase() }

    fun forDifficulty(difficulty: Difficulty): List<String> = when (difficulty) {
        Difficulty.EASY -> easy
        Difficulty.MEDIUM -> medium
        Difficulty.HARD -> hard
    }
}

/**
 * Picks an idea at random from the whole pool of a difficulty. The pool is
 * shuffled into a deck, and each idea comes up once before any idea repeats.
 */
class WordDeck(private val random: Random = Random.Default) {

    private val decks = HashMap<Difficulty, ArrayDeque<String>>()

    /** Next random idea for [difficulty]; [avoid] is the idea already shown. */
    fun next(difficulty: Difficulty, avoid: String? = null): String {
        var deck = decks[difficulty]
        if (deck == null || deck.isEmpty()) {
            deck = ArrayDeque(Words.forDifficulty(difficulty).shuffled(random))
            decks[difficulty] = deck
        }
        var word = deck.removeFirst()
        if (word == avoid && deck.isNotEmpty()) {
            val other = deck.removeFirst()
            deck.addLast(word)
            word = other
        }
        return word
    }
}
