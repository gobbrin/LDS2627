#!/usr/bin/env python3
"""Collect public run/jobs/artifact metadata from GitHub; never trigger a run."""
import argparse,datetime as dt,json,os,re,urllib.request
from pathlib import Path

def main():
    p=argparse.ArgumentParser(description=__doc__);p.add_argument('--repo',required=True);p.add_argument('--run',type=int,required=True);p.add_argument('--dest',type=Path,required=True)
    a=p.parse_args()
    if not re.fullmatch(r'[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+',a.repo):p.error('Usar owner/repo.')
    if a.dest.exists():p.error('O destino deve ser novo.')
    headers={'Accept':'application/vnd.github+json','User-Agent':'G15-S10-evidencias'}
    token=os.environ.get('GH_TOKEN') or os.environ.get('GITHUB_TOKEN')
    if token:headers['Authorization']='Bearer '+token
    def get(path):
        req=urllib.request.Request('https://api.github.com/repos/'+a.repo+path,headers=headers)
        with urllib.request.urlopen(req,timeout=30) as r:return json.load(r)
    root=f'/actions/runs/{a.run}';run=get(root)
    if run.get('repository',{}).get('full_name','').lower()!=a.repo.lower():raise SystemExit('O run pertence a outro repositório.')
    def pages(endpoint,key):
        values=[];page=1
        while True:
            data=get(endpoint+f'?per_page=100&page={page}')[key];values.extend(data)
            if len(data)<100:return values
            page+=1
    result={'recolhido_em':dt.datetime.now(dt.timezone.utc).isoformat(),'run':run,
      'jobs':pages(root+'/jobs','jobs'),'artefactos':pages(root+'/artifacts','artifacts'),
      'nota':'Metadados de execução; conservar também os logs e artefactos antes de expirarem.'}
    a.dest.mkdir(parents=True);(a.dest/'execucao.json').write_text(json.dumps(result,ensure_ascii=False,indent=2)+'\n',encoding='utf-8')
    print(f"Run {a.run}: {run.get('status')} / {run.get('conclusion')}. {len(result['jobs'])} jobs.")
if __name__=='__main__':main()
