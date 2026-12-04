"""Verifica as duas ligações HTTP usadas pela instrumentação, no host e no Android."""
import argparse
import http.client
import json
import subprocess
from urllib.request import build_opener, ProxyHandler


def resposta_valida(caminho, estado, corpo):
    if estado != 200:
        return False
    if caminho == "/health":
        return corpo.strip() == b"Healthy"
    try:
        return json.loads(corpo).get("pronto") is True
    except (ValueError, AttributeError):
        return False


def no_anfitriao(porta, caminho):
    abrir = build_opener(ProxyHandler({})).open
    with abrir(f"http://127.0.0.1:{porta}{caminho}", timeout=3) as resposta:
        return resposta_valida(caminho, resposta.status, resposta.read(4096))


def no_android(adb, porta, caminho):
    pedido = f"GET {caminho} HTTP/1.0\r\nHost: 10.0.2.2\r\nConnection: close\r\n\r\n".encode()
    resultado = subprocess.run(
        [adb, "exec-out", "toybox", "nc", "-w", "4", "10.0.2.2", str(porta)],
        input=pedido, capture_output=True, timeout=6, check=True,
    )
    cabecalho, separador, corpo = resultado.stdout.partition(b"\r\n\r\n")
    linha = cabecalho.splitlines()[0].split() if cabecalho else []
    return bool(separador and len(linha) >= 2 and linha[1] == b"200" and resposta_valida(caminho, 200, corpo))


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--adb", help="Executável adb para verificar as ligações a partir do Android")
    opcoes = parser.parse_args()
    for porta, caminho in [(5100, "/health"), (5199, "/estado")]:
        try:
            pronto = no_android(opcoes.adb, porta, caminho) if opcoes.adb else no_anfitriao(porta, caminho)
        except (OSError, http.client.HTTPException, subprocess.SubprocessError):
            pronto = False
        if not pronto:
            return 1
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
