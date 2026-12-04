#!/usr/bin/env python3
"""Build local release packages. Does not deploy or apply database migrations."""
import argparse,datetime as dt,hashlib,json,os,shutil,subprocess
from pathlib import Path
from urllib.parse import urlparse

def main():
    p=argparse.ArgumentParser(description=__doc__);p.add_argument('--repo',type=Path,default=Path('.'));p.add_argument('--api',required=True);p.add_argument('--dest',type=Path,required=True)
    a=p.parse_args();repo=a.repo.resolve();dest=a.dest.resolve();u=urlparse(a.api)
    if u.scheme!='https' or not u.hostname or u.username or u.password or u.query or u.fragment or u.path.rstrip('/')!='/api/v1':p.error('A API deve ser HTTPS, sem credenciais e terminar em /api/v1.')
    if dest.exists() or dest==repo or repo in dest.parents:p.error('O destino deve ser novo e exterior ao repositório.')
    def run(args,cwd=repo):subprocess.run([str(x) for x in args],cwd=cwd,check=True)
    def git(*args):return subprocess.check_output(['git','-C',str(repo),*args],text=True).strip()
    if git('status','--porcelain'):p.error('A árvore git deve estar limpa; identificar e guardar as alterações antes de preparar a release.')
    sha=git('rev-parse','HEAD');api=a.api.rstrip('/');dest.mkdir(parents=True)
    try:
        backend=repo/'backend';web=repo/'frontend-web';mobile=repo/'frontend-mobile'
        run(['dotnet','restore','CampusCarpool.slnx'],backend)
        run(['dotnet','publish','src/CampusCarpool.Api/CampusCarpool.Api.csproj','-c','Release','-o',dest/'backend'],backend)
        run(['dotnet','ef','migrations','script','--idempotent','--project','src/CampusCarpool.Infrastructure','--startup-project','src/CampusCarpool.Api','--output',dest/'migrations.sql'],backend)
        npm='npm.cmd' if os.name=='nt' else 'npm'
        run([npm,'ci'],web);run([npm,'run','build'],web)
        candidates=list((web/'dist').glob('**/index.html'))
        if len(candidates)!=1:raise RuntimeError('Não foi identificado um único index.html em frontend-web/dist. Conferir angular.json.')
        shutil.copytree(candidates[0].parent,dest/'web')
        (dest/'web/config.json').write_text(json.dumps({'apiBaseUrl':api})+'\n',encoding='utf-8')
        wrapper=['cmd','/c','gradlew.bat'] if os.name=='nt' else ['bash','./gradlew']
        run(wrapper+[f'-PcampusApiUrl={api}/',':app:assembleRelease'],mobile)
        apks=list((mobile/'app/build/outputs/apk/release').glob('*.apk'))
        if not apks:raise RuntimeError('O build não produziu APK release.')
        (dest/'mobile').mkdir()
        for apk in apks:shutil.copy2(apk,dest/'mobile'/apk.name)
        manifest={'sha':sha,'api':api,'preparado_em':dt.datetime.now(dt.timezone.utc).isoformat(),
          'publicado':False,'assinatura_apk':'Verificar/assinar antes da distribuição; este script não assina.',
          'ficheiros':[{'caminho':str(f.relative_to(dest)).replace('\\','/'),'sha256':hashlib.sha256(f.read_bytes()).hexdigest()} for f in sorted(dest.rglob('*')) if f.is_file()]}
        (dest/'manifesto-release.json').write_text(json.dumps(manifest,ensure_ascii=False,indent=2)+'\n',encoding='utf-8')
    except Exception as e:
        (dest/'PREPARACAO-INCOMPLETA.txt').write_text(type(e).__name__+': '+str(e)+'\n',encoding='utf-8')
        raise
    print('Pacotes locais preparados. Conferir manifesto, assinar APK e executar I102 no ambiente escolhido.')
if __name__=='__main__':main()
