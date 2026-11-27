package com.hanmadi.butler.common;

/** 받침에 맞춰 조사를 붙인다("독서실은", "피트니스는"). */
public final class Josa {

    private Josa() {
    }

    public static boolean hasBatchim(String word) {
        if (word == null || word.isEmpty()) {
            return false;
        }
        char c = word.charAt(word.length() - 1);
        if (c < 0xAC00 || c > 0xD7A3) {
            return false;
        }
        return (c - 0xAC00) % 28 != 0;
    }

    public static String eunNeun(String word) {
        return word + (hasBatchim(word) ? "은" : "는");
    }

    public static String eulReul(String word) {
        return word + (hasBatchim(word) ? "을" : "를");
    }
}
