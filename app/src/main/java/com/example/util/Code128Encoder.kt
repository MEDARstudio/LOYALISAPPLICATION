package com.example.util

/**
 * High-performance, self-contained Code 128 (Subset B) 1D barcode generator.
 * Produces an exact boolean array where true = bar (dark) and false = space (light).
 * Conforms to ISO/IEC 15417 Code 128 specifications.
 */
object Code128Encoder {

    // 107 standard Code 128 symbol patterns (values 0 to 106).
    // Each pattern encodes 11 modules (except STOP character 106 which encodes 13 modules).
    private val PATTERNS = arrayOf(
        "11011001100", // 0: ' ' (space)
        "11001101100", // 1: '!'
        "11001100110", // 2: '"'
        "10010011000", // 3: '#'
        "10010001100", // 4: '$'
        "10001001100", // 5: '%'
        "10011001000", // 6: '&'
        "10011000100", // 7: '\''
        "10001100100", // 8: '('
        "11001001000", // 9: ')'
        "11001000100", // 10: '*'
        "11000100100", // 11: '+'
        "10110011100", // 12: ','
        "10011011100", // 13: '-'
        "10011001110", // 14: '.'
        "10111001100", // 15: '/'
        "10011101100", // 16: '0'
        "10011100110", // 17: '1'
        "11001110010", // 18: '2'
        "11001011100", // 19: '3'
        "11001001110", // 20: '4'
        "11011100100", // 21: '5'
        "11001110100", // 22: '6'
        "11101101110", // 23: '7'
        "11101001100", // 24: '8'
        "11100101100", // 25: '9'
        "11100100110", // 26: ':'
        "11101100100", // 27: ';'
        "11100110100", // 28: '<'
        "11100110010", // 29: '='
        "11011011000", // 30: '>'
        "11011000110", // 31: '?'
        "11000110110", // 32: '@'
        "10100011000", // 33: 'A'
        "10001011000", // 34: 'B'
        "10001000110", // 35: 'C'
        "10110001000", // 36: 'D'
        "10001101000", // 37: 'E'
        "10001100010", // 38: 'F'
        "11010001000", // 39: 'G'
        "11000101000", // 40: 'H'
        "11000100010", // 41: 'I'
        "10110111000", // 42: 'J'
        "10110001110", // 43: 'K'
        "10001101110", // 44: 'L'
        "10111011000", // 45: 'M'
        "10111000110", // 46: 'N'
        "10001110110", // 47: 'O'
        "11101110110", // 48: 'P'
        "11010001110", // 49: 'Q'
        "11000101110", // 50: 'R'
        "11011101000", // 51: 'S'
        "11011100010", // 52: 'T'
        "11011101110", // 53: 'U'
        "11101011000", // 54: 'V'
        "11101000110", // 55: 'W'
        "11100010110", // 56: 'X'
        "11101101000", // 57: 'Y'
        "11101100010", // 58: 'Z'
        "11100011010", // 59: '['
        "11101111010", // 60: '\\'
        "11001000010", // 61: ']'
        "11110001010", // 62: '^'
        "10100110000", // 63: '_'
        "10100001100", // 64: '`'
        "10010110000", // 65: 'a'
        "10010000110", // 66: 'b'
        "10000101100", // 67: 'c'
        "10000100110", // 68: 'd'
        "10110010000", // 69: 'e'
        "10110000100", // 70: 'f'
        "10011010000", // 71: 'g'
        "10011000010", // 72: 'h'
        "10000110100", // 73: 'i'
        "10000110010", // 74: 'j'
        "11000010010", // 75: 'k'
        "11001010000", // 76: 'l'
        "11110111010", // 77: 'm'
        "11000010100", // 78: 'n'
        "10001111010", // 79: 'o'
        "10100111100", // 80: 'p'
        "10010111100", // 81: 'q'
        "10010011110", // 82: 'r'
        "10111100100", // 83: 's'
        "10011110100", // 84: 't'
        "10011110010", // 85: 'u'
        "11110100100", // 86: 'v'
        "11110010100", // 87: 'w'
        "11110010010", // 88: 'x'
        "11011011110", // 89: 'y'
        "11011110110", // 90: 'z'
        "11110110110", // 91: '{'
        "10101111000", // 92: '|'
        "10100011110", // 93: '}'
        "10001011110", // 94: '~'
        "10111101000", // 95
        "10111100010", // 96
        "11110101000", // 97
        "11110100010", // 98
        "10111011110", // 99
        "10111101110", // 100
        "11101011110", // 101
        "11110101110", // 102
        "11010000100", // 103: Start A
        "11010010000", // 104: Start B
        "11010011100", // 105: Start C
        "1100011101011" // 106: Stop (13 modules)
    )

    private const val START_B = 104
    private const val STOP = 106
    private const val QUIET_ZONE_MODULES = 10

    /**
     * Encodes any standard ASCII string into a BooleanArray of modules.
     * true = dark bar, false = light space.
     * Includes 10-module quiet zones at start and end.
     */
    fun encode(text: String): BooleanArray {
        val safeText = if (text.isBlank()) "LOYALIS" else text
        val codes = mutableListOf<Int>()

        // 1. Start Code B
        codes.add(START_B)

        // 2. Character values in Code 128 Subset B
        for (ch in safeText) {
            val ascii = ch.code
            val code128Val = when {
                ascii in 32..126 -> ascii - 32
                else -> 0 // default to space for unsupported chars
            }
            codes.add(code128Val)
        }

        // 3. Modulo-103 Checksum: (START_B + sum(pos * val)) % 103
        var checksum = START_B
        for (i in 1 until codes.size) {
            checksum += i * codes[i]
        }
        val checkVal = checksum % 103
        codes.add(checkVal)

        // 4. Stop Code
        codes.add(STOP)

        // 5. Build full bit string
        val sb = StringBuilder()

        // Leading quiet zone
        repeat(QUIET_ZONE_MODULES) { sb.append('0') }

        for (c in codes) {
            sb.append(PATTERNS[c])
        }

        // Trailing quiet zone
        repeat(QUIET_ZONE_MODULES) { sb.append('0') }

        val bitString = sb.toString()
        val result = BooleanArray(bitString.length)
        for (i in bitString.indices) {
            result[i] = (bitString[i] == '1')
        }
        return result
    }
}
