#!/usr/bin/env python3
"""Validate a scenario execution register without inventing results."""
import argparse,csv,json
from collections import Counter
from pathlib import Path

def validate(path):
    with path.open(encoding='utf-8-sig',newline='') as f:rows=list(csv.DictReader(f,delimiter=';'))
    errors=[];seen=set();counts=Counter()
    required=['ID','Cenário','Resultado esperado','Resultado observado','Estado','Data e hora','Executor da sessão','Versão / commit','Evidência']
    if not rows:errors.append('O registo não contém cenários.')
    elif set(required)-rows[0].keys():errors.append('Faltam colunas: '+', '.join(sorted(set(required)-rows[0].keys())))
    for row in rows:
        ident=row.get('ID','').strip();state=row.get('Estado','').strip();counts[state]+=1
        if not ident or ident in seen:errors.append(f'ID vazio ou repetido: {ident}')
        seen.add(ident)
        if state not in ['Aprovado','Falhado','Bloqueado','Por executar','Sem registo individual']:errors.append(f'{ident}: estado inválido.')
        if state in ('Por executar','Sem registo individual'):continue
        for k in required:
            value=row.get(k,'').strip()
            if not value or value.startswith('['):errors.append(f'{ident}: falta {k}.')
        if state in ['Falhado','Bloqueado'] and not row.get('Desvio / defeito','').strip():errors.append(f'{ident}: falta desvio ou causa do bloqueio.')
    return {'total':len(rows),'estados':dict(counts),'erros':errors,
      'registo_completo':not errors and not counts['Por executar'] and not counts['Sem registo individual'],
      'todos_aprovados':bool(rows) and not errors and counts['Aprovado']==len(rows)}
def main():
    p=argparse.ArgumentParser(description=__doc__);p.add_argument('--csv',type=Path,required=True);p.add_argument('--dest',type=Path,required=True)
    a=p.parse_args();r=validate(a.csv)
    a.dest.parent.mkdir(parents=True,exist_ok=True);a.dest.write_text(json.dumps(r,ensure_ascii=False,indent=2)+'\n',encoding='utf-8')
    print(json.dumps(r,ensure_ascii=False));raise SystemExit(0 if r['todos_aprovados'] else 1)
if __name__=='__main__':main()
