// Checks of the QR encoder (Qr.kt has no Android in it, so they run on any computer with the
// Kotlin compiler; they are not part of the app):
//   kotlinc app/src/main/java/uz/famillyapp/parent/Qr.kt checks/QrTest.kt -d out
//   kotlin -cp out QrTestKt
// The expected pictures were made by an independent encoder (python-qrcode 8, level M, byte mode,
// the same mask), row by row in hexadecimal; the same codes were read back with zxing-cpp.
import uz.famillyapp.parent.Qr

var failed = 0
fun check(name: String, ok: Boolean) { if (!ok) { failed++; println("FAIL: $name") } else println("ok: $name") }

/** The code row by row: each row's modules as bits (dark = 1), padded to whole hex digits. */
fun rows(code: Qr.Code): String = (0 until code.size).joinToString("/") { row ->
    val bits = StringBuilder()
    for (column in 0 until code.size) bits.append(if (code.dark(row, column)) '1' else '0')
    while (bits.length % 4 != 0) bits.append('0')
    bits.chunked(4).joinToString("") { it.toInt(2).toString(16) }
}

fun same(name: String, text: String, size: Int, expected: String) {
    val code = Qr.encode(text)
    check("$name: made", code != null && code.size == size)
    check("$name: every module as the independent encoder has it", code != null && rows(code) == expected)
}

fun main() {
    same("the pairing link (version 4)", "https://famillyapp.185-196-215-179.sslip.io/p/123456", 33,
        "fe56553f8/8217c4a08/bae5642e8/ba83912e8/ba81212e8/82a386208/feaaaabf8/00c31d000/be45ebbe0/09c033378/0e792a2a0/247206cf8/6f9129dd0/613fd3e18/5f7c0c770/88508f6a0/976eebd88/540e55378/b651c41a0/0077fe1f0/8324999c0/f8a937248/a7a3a4490/a9e50eb60/baa963fd0/00d6168b8/fe3121aa0/82a8858f0/ba8b28fd8/baebd7cb8/bad02cb40/8278946e0/fefaebb50")
    same("a short link (version 2)", "https://birga.uz/p/987654", 25,
        "febc3f8/828ea08/bacc2e8/ba77ae8/bafe2e8/821ea08/feaabf8/0075000/9ff04b8/ecfd1f0/02e3c48/6d6a278/12db308/dd21c90/da5daf8/8573168/878efb0/009a8b0/fef8a88/8284898/bac1f80/ba99e18/ba354f8/82503b8/feb2848")
    same("one letter (version 1)", "a", 21,
        "fe5bf8/82b208/bad2e8/bab2e8/ba4ae8/823208/feabf8/00c000/82b670/981dc8/2e6b00/559f50/d3dff8/00c828/fe74f0/822238/ba74e0/ba5f40/ba5dd8/823f40/fea930")
    same("42 bytes fill version 3", "z".repeat(42), 29,
        "fe1553f8/82a91208/ba5bbae8/ba42aae8/babd52e8/82791208/feaaabf8/00744000/aa755090/5522aa68/129ee818/84744798/e2cd5740/6dd2aa68/9e36e818/55ec4798/37ed5740/30faaa68/b75ee818/4c044798/a73d5fc0/00daa8e8/fe46fa98/82444898/baf34fc0/ba4cb8f8/baf2e588/82124f90/feb15858")
    same("84 bytes fill version 5", "w".repeat(84), 37,
        "feee035bf8/8231d60a08/ba327ca2e8/baed29f2e8/ba9e035ae8/82e4d60a08/feaaaaabf8/00ef7ca000/8bbe560fc8/94a2035cd0/ff5329f180/b10c7ca328/8228d60e78/15bf835cd0/d27f29f180/e1fe7ca328/2754d60e78/3541835cd0/326129f180/390c7ca328/ae0ad60e78/d815835cd0/e61529f180/9db47ca328/9334d60e78/dc05835cd0/161b29f180/39347ca330/ce80d60ff8/00c78358d0/fee329ea80/82307ca8a8/bafcd60ff8/ba31835e58/ba7329eb00/82107ca1b0/fed8d614f8")
    same("106 bytes fill version 6", "e".repeat(106), 41,
        "fee4217a3f8/82449249208/ba76edb6ae8/bacb217a2e8/bae2217a2e8/82c69249208/feaaaaaabf8/0096edb6800/8bfc5e85fc8/502ca17a3a8/bf5f6db6a48/65e16db6a48/2bcc5e85c50/5815a17a3a8/fb5e6db6a48/61f8edb6a48/b3cc5e85c50/75d8217a3a8/173b6db6a48/8535edb6a48/17ec5e85c50/21ba217a3a8/07bb6db6a48/b591edb6a50/16cede85c48/b046217a3a8/231cedb6a48/50116db6a48/b799de85c50/bc7ca17a3a8/231cedb6a48/1818edb6a48/ff89de85fd0/00b1a17b8a8/fe856db7ac8/8270edb78c8/badabe85fd0/ba13e17ac28/ba432db7448/8250edb6a58/fed2be84dd0")

    check("107 bytes do not fit: no code, the screen shows only the digits", Qr.encode("e".repeat(107)) == null)
    check("the limit counts bytes, not letters", Qr.encode("\u02BB".repeat(53)) != null && Qr.encode("\u02BB".repeat(54)) == null)
    val twice = Qr.encode("https://birga.uz/p/000001")
    val again = Qr.encode("https://birga.uz/p/000001")
    check("the same text gives the same code", twice != null && again != null && rows(twice) == rows(again))
    val other = Qr.encode("https://birga.uz/p/000002")
    check("another code gives another picture", twice != null && other != null && rows(twice) != rows(other))
    println(if (failed == 0) "ALL OK" else "FAILED: $failed")
    if (failed != 0) kotlin.system.exitProcess(1)
}
