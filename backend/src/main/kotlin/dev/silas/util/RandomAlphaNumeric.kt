package dev.silas.util

object RandomAlphaNumeric : (Int) -> String {
    private val charPool: List<Char> = ('a'..'z') + ('A'..'Z') + ('0'..'9')

    override fun invoke(length: Int): String = String(CharArray(length) { charPool.random() })
}
