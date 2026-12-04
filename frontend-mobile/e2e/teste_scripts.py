#!/usr/bin/env python3
"""Testes dos scripts Python dos testes de sistema mobile (e2e/registo-csv.py e e2e/confirmar-testes.py).

Não precisam do emulador nem do anfitrião: usam saídas do `am instrument -r` escritas aqui.
Uso (na pasta frontend-mobile/): python3 e2e/teste_scripts.py
"""
from http.server import BaseHTTPRequestHandler, HTTPServer
from threading import Thread
import importlib
import sys
import tempfile
import unittest
from pathlib import Path

sys.dont_write_bytecode = True
sys.path.insert(0, str(Path(__file__).resolve().parent))
registo = importlib.import_module("registo-csv")
confirmar = importlib.import_module("confirmar-testes")

SEM_NOTIFICACOES = "F006SemPermissaoTest"


def saida_do_am_instrument(resultados, resumo):
    """Texto do `am instrument -r` com um teste por par ((classe, método), código final) e a linha de resumo."""
    linhas = []
    for (classe, metodo), codigo in resultados:
        for fim in ("1", codigo):
            linhas += [f"INSTRUMENTATION_STATUS: class=pt.ipca.g15.campuscarpool.sistema.{classe}",
                       f"INSTRUMENTATION_STATUS: test={metodo}",
                       f"INSTRUMENTATION_STATUS_CODE: {fim}"]
    return "\n".join(linhas + [resumo]) + "\n"


class TesteProntidao(unittest.TestCase):
    def test_api_precisa_de_http_200_e_do_estado_certo(self):
        prontidao = importlib.import_module("prontidao")
        respostas = [(503, b"Healthy"), (200, b"outra aplicacao"), (200, b"Healthy"),
                     (200, b'{"pronto":false}'), (200, b'{"pronto":true}')]
        class Servidor(BaseHTTPRequestHandler):
            def do_GET(self):
                estado, corpo = respostas.pop(0)
                self.send_response(estado)
                self.end_headers()
                self.wfile.write(corpo)

            def log_message(self, *_):
                pass

        with HTTPServer(("127.0.0.1", 0), Servidor) as servidor:
            fio = Thread(target=servidor.serve_forever, daemon=True)
            fio.start()
            try:
                from urllib.error import HTTPError
                with self.assertRaises(HTTPError):
                    prontidao.no_anfitriao(servidor.server_port, "/health")
                self.assertFalse(prontidao.no_anfitriao(servidor.server_port, "/health"))
                self.assertTrue(prontidao.no_anfitriao(servidor.server_port, "/health"))
                self.assertFalse(prontidao.no_anfitriao(servidor.server_port, "/estado"))
                self.assertTrue(prontidao.no_anfitriao(servidor.server_port, "/estado"))
            finally:
                servidor.shutdown()
                fio.join()


class TesteScripts(unittest.TestCase):
    def setUp(self):
        self.pasta = tempfile.TemporaryDirectory()
        self.addCleanup(self.pasta.cleanup)
        self.previstos = list(registo.ler_testes())

    def escrever(self, nome, texto):
        caminho = Path(self.pasta.name) / nome
        caminho.write_text(texto, encoding="utf-8")
        return caminho

    def em_falta(self, texto, excluidas=()):
        """Testes em falta de uma saída do am instrument, como no main de confirmar-testes.py."""
        resultados, _ = registo.ler_instrumentacao(self.escrever("saida.txt", texto))
        previstos = [teste for teste in self.previstos if teste[0] not in excluidas]
        return confirmar.testes_em_falta(previstos, resultados)

    def test_desvio_com_ponto_e_virgula_chega_inteiro(self):
        # Commit 0012a09: o texto do desvio era cortado no primeiro «;».
        desvios = self.escrever("desvios.csv", "Cenário;Tipo;Desvio\nTSM-099;Em parte;Primeira parte; segunda; fim.\n")
        original = registo.DESVIOS
        registo.DESVIOS = desvios
        try:
            self.assertEqual(("Em parte", "Primeira parte; segunda; fim."), registo.ler_desvios()["TSM-099"])
        finally:
            registo.DESVIOS = original

    def test_todos_os_testes_a_passar_nao_falta_nenhum(self):
        texto = saida_do_am_instrument([(teste, "0") for teste in self.previstos], "OK (74 tests)")
        self.assertEqual([], self.em_falta(texto))

    def test_tsm054_saltado_nao_conta_como_passou(self):
        resultados = [(teste, "-4" if teste[0] == SEM_NOTIFICACOES else "0") for teste in self.previstos]
        falta = self.em_falta(saida_do_am_instrument(resultados, "OK (74 tests)"))
        self.assertEqual(1, len(falta))
        self.assertIn(f"{SEM_NOTIFICACOES}.", falta[0])
        self.assertIn("saltado", falta[0])

    def test_selecao_parcial_e_zero_testes_falham(self):
        so_um = saida_do_am_instrument([(self.previstos[0], "0")], "OK (1 test)")
        self.assertEqual(len(self.previstos) - 1, len(self.em_falta(so_um)))
        self.assertEqual(len(self.previstos), len(self.em_falta("OK (0 tests)\n")))

    def test_android_10_so_dispensa_o_tsm054(self):
        sem_054 = [(teste, "0") for teste in self.previstos if teste[0] != SEM_NOTIFICACOES]
        self.assertEqual([], self.em_falta(saida_do_am_instrument(sem_054, "OK (73 tests)"), {SEM_NOTIFICACOES}))
        # Sem a exclusão, o TSM-054 continua a ser exigido.
        self.assertEqual(1, len(self.em_falta(saida_do_am_instrument(sem_054, "OK (73 tests)"))))


if __name__ == "__main__":
    unittest.main()
