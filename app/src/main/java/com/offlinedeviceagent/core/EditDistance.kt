package com.offlinedeviceagent.core

object EditDistance {
    fun atMostOne(left: String, right: String): Boolean {
        if (left == right) return true
        if (kotlin.math.abs(left.length - right.length) > 1) return false

        var leftIndex = 0
        var rightIndex = 0
        var edits = 0
        while (leftIndex < left.length && rightIndex < right.length) {
            if (left[leftIndex] == right[rightIndex]) {
                leftIndex++
                rightIndex++
                continue
            }
            edits++
            if (edits > 1) return false
            when {
                left.length > right.length -> leftIndex++
                left.length < right.length -> rightIndex++
                else -> {
                    leftIndex++
                    rightIndex++
                }
            }
        }
        if (leftIndex < left.length || rightIndex < right.length) edits++
        return edits <= 1
    }
}
