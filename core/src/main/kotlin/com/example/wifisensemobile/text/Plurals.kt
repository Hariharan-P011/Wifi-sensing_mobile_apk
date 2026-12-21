package com.example.wifisensemobile.text

/** "1 reading", "2 readings": the count with the right noun form, so the UI never shows "reading(s)". */
fun plural(n: Int, one: String, many: String = one + "s"): String = "$n ${if (n == 1) one else many}"
