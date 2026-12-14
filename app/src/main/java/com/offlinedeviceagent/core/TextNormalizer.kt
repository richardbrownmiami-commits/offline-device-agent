package com.offlinedeviceagent.core

import java.text.Normalizer

class TextNormalizer(
    private val spellingVariants: Map<String, String>,
    private val numberWords: Map<String, String>,
) {
    fun normalize(input: String): List<String> {
        return tokenize(input).map { token ->
            val spelling = spellingVariants[token] ?: token
            numberWords[spelling] ?: spelling
        }
    }

    companion object {
        private val TOKEN_REGEX = Regex("[\\p{L}\\p{N}]+")

        fun tokenize(input: String): List<String> {
            val folded = Normalizer.normalize(input.lowercase(), Normalizer.Form.NFKC)
            return TOKEN_REGEX.findAll(folded).map { it.value }.toList()
        }
    }
}
