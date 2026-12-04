#!/usr/bin/env python3
"""Prepara a entrega cumulativa m4 a partir de uma revisão Git e dos documentos do grupo."""
import argparse
import datetime as dt
import hashlib
import json
import posixpath
import re
import shutil
import subprocess
import tempfile
import zipfile
from pathlib import Path, PurePosixPath
from urllib.parse import unquote

PROIBIDOS = {'.git', 'node_modules', 'bin', 'obj', '.vs', '.gradle', 'build', '.idea', '__pycache__'}
GESTAO = '01-artefactos-de-gestao'
PROCESSO = '02-artefactos-de-qualidade-de-processo'
QUALIDADE = '03-artefactos-de-qualidade-de-produto'
TECNICOS = '04-artefactos-tecnicos'
PASTAS_OBRIGATORIAS = (GESTAO, PROCESSO, QUALIDADE, TECNICOS)
INDICE = Path('00-indice-e-submissao/m4-readme-v04.md')
ENTREGA = 'docs/.local-context/9-m4/entrega'
BACKEND = f'{QUALIDADE}/03.01-backend'
REQUISITOS = f'{TECNICOS}/04.03-requisitos-e-rtm'
CI = f'{TECNICOS}/04.16-ci-cd'
DESCRICAO_CI = 'm4-descricao-pipeline-ci-cd-v02.md'
NOTA_RTM = 'docs/requisitos/I104-leitura-da-rtm-v03.md'
RTM_MD = f'{ENTREGA}/{REQUISITOS}/m4-requirements-traceability-matrix-v03.md'
# A descrição v02 da cumulativa é a referência do pacote. A v02 de docs/ci é um rascunho distinto.
MAPEAMENTO = {
    f'docs/submissao/{INDICE.as_posix()}': INDICE.as_posix(),
    'backend': f'{TECNICOS}/04.12-backend/m4-v01',
    'backend/database/scripts': f'{TECNICOS}/04.13-scripts-de-base-de-dados/m4-v01',
    'frontend-web': f'{TECNICOS}/04.14-frontend-web/m4-v01',
    'frontend-mobile': f'{TECNICOS}/04.15-frontend-mobile/m4-v01',
    '.github/workflows': f'{CI}/m4-v02',
    'scripts/s10': f'{CI}/m4-v02/scripts/s10',
    'deploy/s10': f'{TECNICOS}/04.19-releases-e-deployment/configuracao',
    'docs/ci/evidencias': f'{CI}/evidencias',
    'docs/ci/m4-descricao-pipeline-sistema-completo-v01.md': f'{CI}/m4-descricao-pipeline-sistema-completo-v01.md',
    'docs/ci/m4-descricao-pipeline-sistema-completo-v01.pdf': f'{CI}/m4-descricao-pipeline-sistema-completo-v01.pdf',
    'docs/ci/m4-relatorio-evidencias-pipeline-ci-cd-v02.md': f'{CI}/m4-relatorio-evidencias-pipeline-ci-cd-v02.md',
    'docs/instalacao': f'{TECNICOS}/04.17-manual-de-instalacao-e-configuracao',
    NOTA_RTM: f'{REQUISITOS}/I104-leitura-da-rtm-v03.md',
    'docs/utilizador': f'{TECNICOS}/04.18-guia-de-utilizador',
    'docs/deployment': f'{TECNICOS}/04.19-releases-e-deployment',
    'docs/gestao': f'{PROCESSO}/02.03-checklist-de-controlo-de-artefactos',
}
CATEGORIAS_FRONTEND = (
    'plano-de-testes', 'testes-de-sistema', 'testes-de-aceitacao',
    'testes-unitarios', 'cobertura-de-testes', 'analise-estatica', 'defeitos',
)
for componente, numero in [('web', '02'), ('mobile', '03')]:
    for ordem, categoria in enumerate(CATEGORIAS_FRONTEND, start=1):
        MAPEAMENTO[f'docs/frontend-{componente}/{categoria}'] = (
            f'{QUALIDADE}/03.{numero}-frontend-{componente}/03.{numero}.{ordem:02d}-{categoria}'
        )

# A pasta de preparação usa a estrutura do pacote. As ferramentas de exportação ficam no repositório.
for pasta in (
    REQUISITOS, f'{TECNICOS}/04.04-casos-de-uso', f'{TECNICOS}/04.05-arquitetura',
    f'{TECNICOS}/04.06-modelos-de-dados', f'{TECNICOS}/04.07-modelos-de-classes',
    f'{TECNICOS}/04.11-documentacao-de-api', f'{TECNICOS}/04.20-documentacao-complementar',
):
    MAPEAMENTO[f'{ENTREGA}/{pasta}'] = pasta
for componente in ('web', 'mobile'):
    # Os PDF v01 desta pasta foram gerados antes da reposição do texto aprovado.
    pasta = MAPEAMENTO[f'docs/frontend-{componente}/testes-de-sistema']
    ficheiro = f'{pasta}/m4-especificacao-testes-sistema-frontend-{componente}-v02.pdf'
    MAPEAMENTO[f'{ENTREGA}/{ficheiro}'] = ficheiro

# O plano de testes backend m4 v01 vem da cumulativa.
DOCUMENTOS_BACKEND = {
    '03.01.02-testes-unitarios': ('testes/m4-especificacao-testes-unitarios-backend-v01.md',),
    '03.01.03-testes-de-integracao': ('testes/m4-especificacao-testes-integracao-backend-v01.md',),
    '03.01.06-analise-estatica': ('qualidade/analise-estatica/m4-relatorio-analise-estatica-backend-v01.md',),
    '03.01.07-defeitos': ('qualidade/m4-registo-defeitos-backend-v01.md',),
}
for pasta, ficheiros in DOCUMENTOS_BACKEND.items():
    for ficheiro in ficheiros:
        MAPEAMENTO[f'docs/backend/{ficheiro}'] = f'{BACKEND}/{pasta}/{Path(ficheiro).name}'


# Os formatos finais dos artefactos condicionais são confirmados na CCA.
PASTAS_CONDICIONAIS = {
    MAPEAMENTO[f'docs/frontend-{componente}/{categoria}']
    for componente in ('web', 'mobile')
    for categoria in ('testes-unitarios', 'cobertura-de-testes', 'defeitos')
}
CONDICIONAIS = [
    Path(f'{BACKEND}/03.01.07-defeitos/m4-registo-defeitos-backend-v01.md'),
    Path(MAPEAMENTO['docs/frontend-web/testes-unitarios']) / 'm4-relatorio-testes-unitarios-frontend-web-v01.md',
    Path(MAPEAMENTO['docs/frontend-web/cobertura-de-testes']) / 'm4-relatorio-cobertura-testes-frontend-web-v01.md',
    Path(MAPEAMENTO['docs/frontend-web/defeitos']) / 'm4-registo-defeitos-frontend-web-v01.md',
    Path(MAPEAMENTO['docs/frontend-mobile/testes-unitarios']) / 'm4-relatorio-testes-unitarios-frontend-mobile-v01.md',
    Path(MAPEAMENTO['docs/frontend-mobile/cobertura-de-testes']) / 'm4-relatorio-cobertura-testes-frontend-mobile-v01.md',
    Path(MAPEAMENTO['docs/frontend-mobile/defeitos']) / 'm4-registo-defeitos-frontend-mobile-v01.md',
    Path(MAPEAMENTO['docs/instalacao']) / 'm4-folha-evidencia-instalacao-v01.md',
    Path(MAPEAMENTO['docs/utilizador']) / 'm4-folha-evidencia-utilizacao-v01.md',
    Path(MAPEAMENTO['docs/deployment']) / 'm4-folha-evidencia-publicacao-v01.md',
]


def copy_file(origem, destino):
    """Copia um ficheiro ou devolve a mensagem a registar no relatório."""
    if origem.is_symlink() or destino.is_symlink():
        return f'Ligação simbólica não permitida na entrega: {origem} → {destino}'
    try:
        if destino.exists():
            if not destino.is_file() or destino.read_bytes() != origem.read_bytes():
                return f'Conflito de versão cumulativa: {destino}. Criar nova versão ou resolver explicitamente.'
            return None
        destino.parent.mkdir(parents=True, exist_ok=True)
        shutil.copy2(origem, destino)
    except (FileExistsError, NotADirectoryError):
        return f'Conflito de versão cumulativa: {destino}. Um ficheiro impede a criação da pasta de destino.'
    return None


def copy_tree(origem, destino):
    """Copia os ficheiros da pasta e devolve todos os conflitos encontrados."""
    if origem.is_symlink():
        return [f'Ligação simbólica não permitida na entrega: {origem}']
    erros = []
    for ficheiro in sorted(origem.rglob('*')):
        relativo = ficheiro.relative_to(origem)
        if ficheiro.is_symlink():
            erros.append(f'Ligação simbólica não permitida na entrega: {ficheiro}')
        elif set(relativo.parts) & PROIBIDOS or ficheiro.suffix.lower() == '.zip':
            continue
        elif ficheiro.is_file():
            mensagem = copy_file(ficheiro, destino / relativo)
            if mensagem:
                erros.append(mensagem)
    return erros


def copiar_mapeamento(exportacao, projeto):
    """Aplica o mapeamento e reúne conflitos e origens obrigatórias em falta."""
    erros = []
    for origem, destino in MAPEAMENTO.items():
        caminho_origem = exportacao / origem
        caminho_destino = projeto / destino
        # A cumulativa pode fornecer o índice final preparado pelo grupo.
        if Path(destino) == INDICE and caminho_destino.is_file():
            continue
        if caminho_origem.is_symlink() or caminho_origem.is_file():
            mensagem = copy_file(caminho_origem, caminho_destino)
            if mensagem:
                erros.append(mensagem)
        elif caminho_origem.is_dir():
            erros.extend(copy_tree(caminho_origem, caminho_destino))
        elif destino not in PASTAS_CONDICIONAIS and Path(destino) not in CONDICIONAIS:
            erros.append(f'Origem mapeada ausente no commit: {origem}')
    return erros


def caminhos_tecnicos():
    # Documentação técnica e exportações previstas para m4.
    return [
        f'{REQUISITOS}/m4-especificacao-requisitos-v03.md',
        f'{REQUISITOS}/m4-especificacao-requisitos-v03.pdf',
        f'{REQUISITOS}/m4-checklist-aprovacao-requisitos-v03.xlsx',
        f'{REQUISITOS}/m4-checklist-aprovacao-requisitos-v03.pdf',
        f'{REQUISITOS}/m4-requirements-traceability-matrix-v03.md',
        f'{REQUISITOS}/m4-requirements-traceability-matrix-v03.xlsx',
        f'{REQUISITOS}/m4-requirements-traceability-matrix-v03.pdf',
        f'{TECNICOS}/04.04-casos-de-uso/m4-especificacoes-casos-uso-v03.md',
        f'{TECNICOS}/04.04-casos-de-uso/m4-especificacoes-casos-uso-v03.pdf',
        f'{TECNICOS}/04.05-arquitetura/m4-documentacao-arquitetura-v03.md',
        f'{TECNICOS}/04.05-arquitetura/m4-documentacao-arquitetura-v03.pdf',
        f'{TECNICOS}/04.06-modelos-de-dados/m4-modelo-de-dados-campus-carpool-v03.md',
        f'{TECNICOS}/04.06-modelos-de-dados/m4-modelo-de-dados-campus-carpool-v03.pdf',
        f'{TECNICOS}/04.07-modelos-de-classes/m4-modelo-classes-backend-v03.md',
        f'{TECNICOS}/04.07-modelos-de-classes/m4-modelo-classes-backend-v03.pdf',
        f'{TECNICOS}/04.07-modelos-de-classes/m4-modelo-classes-frontend-web-v02.md',
        f'{TECNICOS}/04.07-modelos-de-classes/m4-modelo-classes-frontend-web-v02.pdf',
        f'{TECNICOS}/04.07-modelos-de-classes/m4-modelo-classes-frontend-mobile-v02.md',
        f'{TECNICOS}/04.07-modelos-de-classes/m4-modelo-classes-frontend-mobile-v02.pdf',
        f'{TECNICOS}/04.11-documentacao-de-api/m4-documentacao-api-v03.md',
        f'{TECNICOS}/04.11-documentacao-de-api/m4-documentacao-api-v03.pdf',
        f'{TECNICOS}/04.20-documentacao-complementar/m4-ad-001-estados-viagens-pedidos-v03.md',
        f'{TECNICOS}/04.20-documentacao-complementar/m4-ad-001-estados-viagens-pedidos-v03.pdf',
        f'{TECNICOS}/04.20-documentacao-complementar/m4-ad-002-regras-pontos-rotas-custos-v03.md',
        f'{TECNICOS}/04.20-documentacao-complementar/m4-ad-002-regras-pontos-rotas-custos-v03.pdf',
        f'{TECNICOS}/04.20-documentacao-complementar/m4-ad-003-permissoes-acesso-dados-pessoais-v03.md',
        f'{TECNICOS}/04.20-documentacao-complementar/m4-ad-003-permissoes-acesso-dados-pessoais-v03.pdf',
    ]


def caminhos_operacao():
    instalacao = MAPEAMENTO['docs/instalacao']
    utilizador = MAPEAMENTO['docs/utilizador']
    publicacao = MAPEAMENTO['docs/deployment']
    # Pipeline, manuais e publicação.
    return [
        f'{CI}/{DESCRICAO_CI}',
        f'{CI}/m4-relatorio-evidencias-pipeline-ci-cd-v02.md',
        f'{instalacao}/m4-manual-instalacao-configuracao-v02.pdf',
        f'{utilizador}/m4-guia-utilizador-amostra-v01.pdf',
        f'{publicacao}/m4-notas-release-v02.md',
        f'{publicacao}/m4-guia-deployment-v01.pdf',
        f'{publicacao}/m4-registo-publicacao-sistema-completo-v01.md',
        f'{publicacao}/m4-registo-publicacao-sistema-completo-v01.pdf',
    ]


def caminhos_backend():
    # Plano cumulativo, especificações e resultados do backend.
    return [
        f'{BACKEND}/03.01.01-plano-de-testes/m4-plano-testes-backend-v01.md',
        f'{BACKEND}/03.01.01-plano-de-testes/m4-plano-testes-backend-v01.docx',
        f'{BACKEND}/03.01.01-plano-de-testes/m4-plano-testes-backend-v01.pdf',
        f'{BACKEND}/03.01.02-testes-unitarios/m4-especificacao-testes-unitarios-backend-v01.md',
        f'{BACKEND}/03.01.02-testes-unitarios/m4-resultados-testes-unitarios-backend-v01.pdf',
        f'{BACKEND}/03.01.03-testes-de-integracao/m4-especificacao-testes-integracao-backend-v01.md',
        f'{BACKEND}/03.01.03-testes-de-integracao/m4-resultados-testes-integracao-backend-v01.pdf',
        f'{BACKEND}/03.01.04-cobertura-de-testes/m4-relatorio-cobertura-testes-backend-v01.pdf',
        f'{BACKEND}/03.01.05-postman/m4-collection-postman-v01.json',
        f'{BACKEND}/03.01.06-analise-estatica/m4-relatorio-analise-estatica-backend-v01.md',
        f'{BACKEND}/03.01.06-analise-estatica/m4-relatorio-analise-estatica-backend-v01.pdf',
    ]


VERSAO_FRONTEND = {'web': '02', 'mobile': '03'}
ISSUE_SISTEMA = {'web': '097', 'mobile': '098'}
ISSUE_ACEITACAO = {'web': '099', 'mobile': '100'}


def caminhos_frontend(componente):
    documentos = f'docs/frontend-{componente}'
    plano = MAPEAMENTO[f'{documentos}/plano-de-testes']
    sistema = MAPEAMENTO[f'{documentos}/testes-de-sistema']
    aceitacao = MAPEAMENTO[f'{documentos}/testes-de-aceitacao']
    analise = MAPEAMENTO[f'{documentos}/analise-estatica']
    versao = VERSAO_FRONTEND[componente]
    versao_aceitacao_revista = {'web': '03', 'mobile': '04'}[componente]
    # Planos e especificações v01 aprovados, versões novas e registos dos cenários.
    return [
        f'{plano}/m4-plano-testes-frontend-{componente}-v01.md',
        f'{plano}/m4-plano-testes-frontend-{componente}-v02.md',
        f'{sistema}/m4-especificacao-testes-sistema-frontend-{componente}-v01.md',
        f'{sistema}/m4-especificacao-testes-sistema-frontend-{componente}-v02.md',
        f'{sistema}/m4-especificacao-testes-sistema-frontend-{componente}-v02.pdf',
        f'{sistema}/m4-especificacao-testes-sistema-frontend-{componente}-v03.md',
        f'{sistema}/m4-especificacao-testes-sistema-frontend-{componente}-v03.pdf',
        f'{sistema}/m4-resultados-testes-sistema-frontend-{componente}-v01.pdf',
        f'{sistema}/I{ISSUE_SISTEMA[componente]}-registo-cenarios-v01.csv',
        f'{aceitacao}/m4-especificacao-testes-aceitacao-frontend-{componente}-v{versao}.md',
        f'{aceitacao}/m4-especificacao-testes-aceitacao-frontend-{componente}-v{versao}.pdf',
        f'{aceitacao}/m4-especificacao-testes-aceitacao-frontend-{componente}-v{versao_aceitacao_revista}.md',
        f'{aceitacao}/m4-especificacao-testes-aceitacao-frontend-{componente}-v{versao_aceitacao_revista}.pdf',
        f'{aceitacao}/m4-relatorio-simulacao-testes-aceitacao-frontend-{componente}-v01.pdf',
        f'{aceitacao}/I{ISSUE_ACEITACAO[componente]}-registo-cenarios-v01.csv',
        f'{analise}/m4-relatorio-analise-estatica-frontend-{componente}-v{versao}.pdf',
    ]


def caminhos_obrigatorios():
    backlog = f'{GESTAO}/01.04-backlog-de-projeto'
    cca = MAPEAMENTO['docs/gestao']
    # Índice, gestão, qualidade de processo e documentação dos componentes.
    return [
        INDICE,
        f'{backlog}/m4-s10-sprint-backlog-v02.xlsx',
        f'{backlog}/m4-s10-sprint-backlog-v02.pdf',
        f'{cca}/m4-checklist-controlo-artefactos-v07.xlsx',
        f'{cca}/m4-checklist-controlo-artefactos-v07.pdf',
        *caminhos_tecnicos(),
        *caminhos_operacao(),
        *caminhos_backend(),
        *caminhos_frontend('web'),
        *caminhos_frontend('mobile'),
    ]


def validar_qualidade(projeto):
    # Cada issue de I097 a I109 precisa de um PDF de revisão e outro de auditoria.
    erros = []
    for pasta, sufixo in [('02.04-revisoes', 'relatorio-revisao'),
                          ('02.05-auditorias-de-qualidade', 'checklist-auditor(?:ia)?')]:
        relativo = Path(PROCESSO) / pasta
        nomes = {caminho.name for caminho in (projeto / relativo).glob('*') if caminho.is_file()}
        for issue in range(97, 110):
            padrao = fr'm4-s10-i{issue:03d}-(?:\d{{8}}-)?{sufixo}-v01(?:_signed)*\.pdf'
            if not any(re.fullmatch(padrao, nome, re.I) for nome in nomes):
                erros.append(f'PDF de qualidade ausente: {relativo.as_posix()} (I{issue:03d})')
    return erros


def validar_indice(projeto, formal):
    erros = []
    indice = projeto / INDICE
    # No fecho, conferir também os README anteriores e a estrutura dos quatro índices.
    if formal:
        for nome in ('m1-readme-v01.md', 'm2-readme-v02.md', 'm3-readme-v03.md'):
            relativo = INDICE.with_name(nome)
            if not (projeto / relativo).is_file():
                erros.append(f'README de {nome[:2]} ausente: {relativo.as_posix()}')
    if not indice.is_file():
        return erros
    conteudo = indice.read_text(encoding='utf-8')
    if formal:
        secoes = re.split(r'^#{2,6}\s+[^\n]*\bíndice\b[^\n]*\bm([1-4])\b[^\n]*$', conteudo,
                          flags=re.I | re.M)
        colunas = '| Entregável | Obrigatório | Pasta | Versão | Link | Verificado |'
        if secoes[1::2] != ['4', '3', '2', '1'] or any(colunas not in parte for parte in secoes[2::2]):
            erros.append(f'Índices m4, m3, m2 e m1 em falta ou incompletos: {INDICE.as_posix()}')
    raiz = projeto.resolve()
    for ligacao in re.findall(r'\]\(([^)]+)\)', conteudo):
        relativo = Path(unquote(ligacao))
        alvo = (indice.parent / relativo).resolve()
        if relativo.is_absolute() or not alvo.is_relative_to(raiz):
            erros.append(f'Ligação inválida no índice: {ligacao}')
        elif not alvo.exists() and alvo.relative_to(raiz) not in CONDICIONAIS:
            erros.append(f'Ligação inválida no índice: {ligacao}')
    return erros


def validar(projeto, formal=False):
    """Confere a estrutura, os ficheiros obrigatórios e o índice."""
    erros = []
    for pasta in PASTAS_OBRIGATORIAS:
        if not (projeto / pasta).is_dir():
            erros.append(f'Pasta obrigatória ausente: {pasta}')
    for caminho in projeto.rglob('*'):
        relativo = caminho.relative_to(projeto)
        if caminho.is_symlink() or set(relativo.parts) & PROIBIDOS or caminho.suffix.lower() == '.zip':
            erros.append(f'Entrada proibida: {relativo.as_posix()}')
    for relativo in caminhos_obrigatorios():
        if not (projeto / relativo).is_file():
            erros.append(f'Artefacto obrigatório ausente: {relativo}')
    for origem in ('backend', 'frontend-web', 'frontend-mobile', '.github/workflows'):
        relativo = MAPEAMENTO[origem]
        if not any(caminho.is_file() for caminho in (projeto / relativo).rglob('*')):
            erros.append(f'Componente ausente: {relativo}')
    erros.extend(validar_qualidade(projeto))
    erros.extend(validar_indice(projeto, formal))
    return erros


def avisos_entrega(projeto):
    avisos = ['O PDF da RTM v03 está por reexportar.']
    for relativo in CONDICIONAIS:
        if not (projeto / relativo).is_file():
            avisos.append(f'Artefacto condicional ausente: {relativo.as_posix()}')
    return avisos


def adaptar_ligacoes_rastreio(projeto):
    """Ajusta os links da I104 e da RTM na cópia de montagem."""
    for origem, destino in ((NOTA_RTM, MAPEAMENTO[NOTA_RTM]),
                            (RTM_MD, f'{REQUISITOS}/{Path(RTM_MD).name}')):
        ficheiro = projeto / destino
        if not ficheiro.is_file():
            continue

        def ligar_ao_pacote(link):
            alvo = link[1]
            if not alvo.startswith('../'):
                return link[0]
            caminho, separador, ancora = alvo.partition('#')
            local = PurePosixPath(posixpath.normpath(f'{PurePosixPath(origem).parent}/{caminho}'))
            for pasta in (local, *local.parents):
                if pasta.as_posix() in MAPEAMENTO:
                    alvo_pacote = PurePosixPath(MAPEAMENTO[pasta.as_posix()]) / local.relative_to(pasta)
                    relativo = posixpath.relpath(alvo_pacote, PurePosixPath(destino).parent)
                    return f']({relativo}{separador}{ancora})'
            return link[0]

        texto = ficheiro.read_text(encoding='utf-8')
        adaptado = re.sub(r'\]\(([^)]+)\)', ligar_ao_pacote, texto)
        if adaptado != texto:
            ficheiro.write_text(adaptado, encoding='utf-8')


def copiar_commit(git, sha, projeto):
    # Exportar o commit separadamente para incluir apenas os caminhos mapeados.
    with tempfile.TemporaryDirectory(prefix='g15-m4-') as temporaria:
        arquivo = Path(temporaria) / 'codigo.zip'
        subprocess.run(git + ['archive', '--format=zip', '--output', str(arquivo), sha], check=True)
        exportacao = Path(temporaria) / 'codigo'
        with zipfile.ZipFile(arquivo) as zip_codigo:
            for entrada in zip_codigo.infolist():
                caminho = PurePosixPath(entrada.filename)
                if caminho.is_absolute() or '..' in caminho.parts:
                    raise ValueError('Caminho não seguro no arquivo git.')
            zip_codigo.extractall(exportacao)
        return copiar_mapeamento(exportacao, projeto)


def criar_zip(projeto, destino):
    arquivo = destino / '20262027-G15-m4.ZIP'
    with zipfile.ZipFile(arquivo, 'w', zipfile.ZIP_DEFLATED) as zip_entrega:
        for ficheiro in sorted(projeto.rglob('*')):
            if ficheiro.is_file():
                zip_entrega.write(ficheiro, ficheiro.relative_to(projeto.parent))
    return hashlib.sha256(arquivo.read_bytes()).hexdigest()


def main():
    """Monta a cópia, escreve o relatório e cria o ZIP se o grupo declarar o fecho e não houver erros."""
    argumentos = argparse.ArgumentParser(description=__doc__)
    argumentos.add_argument('--repo', type=Path, default=Path('.'))
    argumentos.add_argument('--ref', required=True)
    argumentos.add_argument('--cumulativo', type=Path, required=True,
                            help='Pasta projeto com versões anteriores e documentos m4 assinados.')
    argumentos.add_argument('--dest', type=Path, required=True)
    argumentos.add_argument('--fecho-validado', action='store_true')
    opcoes = argumentos.parse_args()
    repositorio = opcoes.repo.resolve()
    destino = opcoes.dest.resolve()
    cumulativa = opcoes.cumulativo.resolve()
    if not cumulativa.is_dir():
        argumentos.error('A pasta cumulativa não existe.')
    if destino.exists() or repositorio in destino.parents or cumulativa in destino.parents:
        argumentos.error('Usar destino novo fora do repositório e da origem cumulativa.')

    git = ['git', '-C', str(repositorio)]
    sha = subprocess.check_output(git + ['rev-parse', '--verify', opcoes.ref + '^{commit}'], text=True).strip()
    projeto = destino / '20262027-G15-m4/projeto'
    projeto.mkdir(parents=True)
    erros = copy_tree(cumulativa, projeto)
    erros.extend(copiar_commit(git, sha, projeto))
    if not erros:
        adaptar_ligacoes_rastreio(projeto)
    erros.extend(validar(projeto, formal=opcoes.fecho_validado))
    avisos = avisos_entrega(projeto)
    relatorio = {
        'sha': sha,
        'gerado_em': dt.datetime.now(dt.timezone.utc).isoformat(),
        'erros': erros,
        'avisos': avisos,
        'verificacao': ('Presença de ficheiros, hierarquia e ligações do índice. '
                        'O grupo confirma o conteúdo, as assinaturas e a aceitação.'),
        'fecho_declarado_pelo_grupo': opcoes.fecho_validado,
        'zip_final_criado': False,
    }
    if not erros and opcoes.fecho_validado:
        relatorio['sha256'] = criar_zip(projeto, destino)
        relatorio['zip_final_criado'] = True
    caminho_relatorio = destino / 'verificacao-entrega.json'
    caminho_relatorio.write_text(json.dumps(relatorio, ensure_ascii=False, indent=2) + '\n', encoding='utf-8')
    print(json.dumps({
        'erros': len(erros),
        'avisos': len(avisos),
        'zip_final_criado': relatorio['zip_final_criado'],
        'relatorio': str(caminho_relatorio),
    }, ensure_ascii=False))
    raise SystemExit(1 if erros else 0)


if __name__ == '__main__':
    main()
