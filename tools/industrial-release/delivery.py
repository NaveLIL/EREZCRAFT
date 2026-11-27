"""Use the actual patched launcher Installer against public signed HTTPS releases."""
from pathlib import Path
import argparse,os,subprocess
p=argparse.ArgumentParser();p.add_argument('--build-only',action='store_true');a=p.parse_args()
root=Path(__file__).resolve().parents[2];stage=root/'.verification/industrial-performance-release';project=stage/'installer-check'
if not a.build_only:assert not (stage/'delivery-instance').exists(),'Fresh synthetic profile required'
(project/'src').mkdir(parents=True,exist_ok=True);(project/'src/main.rs').write_bytes(Path(__file__).with_name('DeliveryCheck.rs').read_bytes())
(project/'Cargo.toml').write_text('''[package]
name="industrial-performance-delivery-check"
version="0.1.0"
edition="2021"
[workspace]
resolver="2"
[patch.crates-io]
portablemc={path="D:/repos/erezcraft/vendor/portablemc"}
[dependencies]
erezcraft-core={path="D:/repos/erezcraft/crates/launcher-core"}
tokio={version="1",features=["macros","rt-multi-thread"]}
serde_json="1"
''',encoding='utf8')
subprocess.run(['C:/Users/Dimon/.cargo/bin/cargo.exe','build' if a.build_only else 'run','--offline','--release','--manifest-path',str(project/'Cargo.toml')],cwd=root,env=dict(os.environ,CARGO_TARGET_DIR='D:/repos/erezcraft/target',CARGO_BUILD_JOBS='2'),check=True)
