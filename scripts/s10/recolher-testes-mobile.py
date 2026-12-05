#!/usr/bin/env python3
"""Archive existing test reports. Does not execute tests or certify freshness."""
import argparse, datetime as dt, hashlib, json, shutil, subprocess
from pathlib import Path
import xml.etree.ElementTree as ET

def git(repo,*args):
    p=subprocess.run(['git','-C',str(repo),*args],capture_output=True,text=True,check=True)
    return p.stdout.strip()
def main():
    p=argparse.ArgumentParser(description=__doc__)
    p.add_argument('--repo',type=Path,default=Path('.'))
    p.add_argument('--componente',choices=['web','mobile'],required=True)
    p.add_argument('--dest',type=Path,required=True)
    a=p.parse_args(); repo=a.repo.resolve(); dest=a.dest.resolve()
    if dest.exists():p.error('O destino deve ser novo, para preservar execuções anteriores.')
    component=repo/('frontend-'+a.componente)
    patterns=(['coverage/**/*.xml','coverage/**/lcov.info','test-results/**/*.xml','reports/**/*.xml']
      if a.componente=='web' else
      ['app/build/test-results/**/*.xml','app/build/outputs/androidTest-results/**/*.xml',
       'app/build/reports/jacoco/**/*.xml','app/build/reports/lint-results*.xml',
       'core/build/test-results/**/*.xml'])
    files=sorted(set(f for pat in patterns for f in component.glob(pat) if f.is_file()))
    if not files:p.error('Não foram encontrados relatórios. Executar os testes e conferir os caminhos.')
    # A previous evidence directory must not be re-ingested as test output.
    if component in dest.parents:p.error('Guardar a evidência fora da pasta do componente.')
    result={'componente':a.componente,'recolhido_em':dt.datetime.now(dt.timezone.utc).isoformat(),
       'sha':git(repo,'rev-parse','HEAD'),'alteracoes_locais':git(repo,'status','--short'),
       'nota':'Recolha de ficheiros existentes; a data de recolha não é a data da execução.',
       'ficheiros':[]}
    dest.mkdir(parents=True)
    for f in files:
        rel=f.relative_to(repo); target=dest/'relatorios'/rel
        target.parent.mkdir(parents=True,exist_ok=True);shutil.copy2(f,target)
        record={'caminho':str(rel).replace('\\','/'),'sha256':hashlib.sha256(f.read_bytes()).hexdigest(),
          'modificado_em':dt.datetime.fromtimestamp(f.stat().st_mtime,dt.timezone.utc).isoformat()}
        if f.name=='lcov.info':
            lines=f.read_text(errors='replace').splitlines()
            total=sum(int(s[3:]) for s in lines if s.startswith('LF:'))
            hit=sum(int(s[3:]) for s in lines if s.startswith('LH:'))
            record['cobertura_linhas']={'cobertas':hit,'total':total,'percentagem':round(hit/total*100,4) if total else None}
        elif f.suffix=='.xml':
            try:
                root=ET.parse(f).getroot();tag=root.tag.split('}')[-1]
                if tag in ['testsuite','testsuites']:
                    suites=[root] if tag=='testsuite' else list(root.iter('testsuite'))
                    leaves=[s for s in suites if not s.findall('testsuite')]
                    record['junit']={k:sum(int(s.get(k,'0')) for s in leaves) for k in ['tests','failures','errors','skipped']}
                elif tag=='report':
                    for count in root.findall('counter'):
                        if count.get('type')=='LINE':
                            covered=int(count.get('covered','0'));missed=int(count.get('missed','0'))
                            record['cobertura_linhas']={'cobertas':covered,'total':covered+missed,
                              'percentagem':round(covered/(covered+missed)*100,4) if covered+missed else None}
            except (ET.ParseError,ValueError) as err:record['erro_leitura']=str(err)
        result['ficheiros'].append(record)
    (dest/'resumo.json').write_text(json.dumps(result,ensure_ascii=False,indent=2)+'\n',encoding='utf-8')
    print(f'Recolhidos {len(files)} relatórios. Conferir resumo.json e associar o log da execução.')
if __name__=='__main__':main()
