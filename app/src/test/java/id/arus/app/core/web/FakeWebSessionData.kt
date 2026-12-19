package id.arus.app.core.web

class FakeWebSessionData : WebSessionData {
    var clears = 0

    override suspend fun clear() {
        clears++
    }
}
