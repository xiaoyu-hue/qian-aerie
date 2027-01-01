// Copyright 2027 xiaoyu-hue
// SPDX-License-Identifier: Apache-2.0

package app.aerie.qian.core.security

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.Base64

class PowSolverTest {
    // 由 altcha 2.6.0 Python 库生成的固定向量（cost=500，SHA-256 算法）
    private val vectorChallenge = """{"parameters":{"algorithm":"SHA-256","cost":500,"keyLength":32,"keyPrefix":"00","nonce":"683e3d1f4718983bbec591e0664d00f3","salt":"7032868d97073d6fe8aeabe78d5a38e1"},"signature":"4d295748a460cb99736245576b84aff8450d6df0a8e90320fbe8657f9d698c67"}"""

    @Test
    fun `solves known vector with exact counter and derived key`() {
        val payload = PowSolver.solve(vectorChallenge)
        assertNotNull(payload)
        val decoded = JSONObject(String(Base64.getDecoder().decode(payload), Charsets.UTF_8))
        val solution = decoded.getJSONObject("solution")
        assertEquals(332, solution.getInt("counter"))
        assertEquals("005a472d9ac03f3b96934dc3eb68334e023b929e243b6a4de4058b9d4a5d26b2", solution.getString("derivedKey"))
        val params = decoded.getJSONObject("challenge").getJSONObject("parameters")
        assertEquals("SHA-256", params.getString("algorithm"))
        assertEquals("683e3d1f4718983bbec591e0664d00f3", params.getString("nonce"))
    }

    @Test
    fun `unsupported algorithm returns null`() {
        val challenge = """{"parameters":{"algorithm":"PBKDF2/SHA-256","cost":10,"keyLength":32,"keyPrefix":"00","nonce":"683e3d1f4718983bbec591e0664d00f3","salt":"7032868d97073d6fe8aeabe78d5a38e1"},"signature":"x"}"""
        assertNull(PowSolver.solve(challenge))
    }

    @Test
    fun `malformed challenge returns null instead of throwing`() {
        assertNull(PowSolver.solve("not json"))
        assertNull(PowSolver.solve("{}"))
        assertNull(PowSolver.solve("""{"parameters":{"algorithm":"SHA-256","cost":1,"keyLength":32,"keyPrefix":"00","nonce":"zz","salt":"00"}}"""))
    }
}
