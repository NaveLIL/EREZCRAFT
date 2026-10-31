"""Build the delivery probe against the launcher's actual patched core."""
from pathlib import Path
import os,subprocess
ROOT=Path(__file__).resolve().parents[1];stage=ROOT/'.verification/avatar-pk03-release';project=stage/'installer-check'
assert not (stage/'delivery-instance').exists(),'A fresh synthetic instance is required; no existing instance is removed'
(project/'src').mkdir(parents=True,exist_ok=True)
(project/'src/main.rs').write_bytes((ROOT/'tools/AvatarDeliveryCheck.rs').read_bytes())
(project/'Cargo.toml').write_text('''[package]
name="avatar-delivery-check"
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
env=dict(os.environ,CARGO_TARGET_DIR='D:/repos/erezcraft/target',CARGO_BUILD_JOBS='2')
subprocess.run(['cargo','run','--offline','--release','--manifest-path',str(project/'Cargo.toml')],cwd=ROOT,env=env,check=True)
