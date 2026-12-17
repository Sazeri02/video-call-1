package app.didar

import app.didar.net.Api
import org.json.JSONArray
import org.junit.Assert.assertEquals
import org.junit.Test

class ApiParseTest {
    @Test
    fun parsesIceServers() {
        val arr = JSONArray(
            """[{"urls":["stun:a:3478","stun:b:3478"]},{"urls":"turn:t:443?transport=tcp","username":"u","credential":"p"},{"urls":[]}]"""
        )
        val list = Api.parseIce(arr)
        assertEquals(2, list.size)
        assertEquals(listOf("stun:a:3478", "stun:b:3478"), list[0].urls)
        assertEquals("u", list[1].username)
        assertEquals("p", list[1].credential)
    }
}
