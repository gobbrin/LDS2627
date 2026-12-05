package pt.ipca.g15.campuscarpool

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * RC28-17: a configuração de rede de release (`src/main`) só permite HTTPS; o texto claro para o
 * emulador e o localhost fica só na variante debug. Lê os ficheiros do módulo (os testes correm
 * na pasta `app`).
 */
class ConfiguracaoRedeTest {
    @Test fun releaseSoPermiteHttps() {
        val xml = File("src/main/res/xml/network_security_config.xml").readText()
        assertTrue(xml.contains("cleartextTrafficPermitted=\"false\""))
        assertFalse(xml.contains("domain-config"))
    }

    @Test fun debugPermiteOEmuladorEOLocalhost() {
        val xml = File("src/debug/res/xml/network_security_config.xml").readText()
        assertTrue(xml.contains("10.0.2.2"))
        assertTrue(xml.contains("localhost"))
    }
}
