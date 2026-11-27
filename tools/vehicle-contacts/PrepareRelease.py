"""Prepare alpha43 using the audited H01 publication workflow, without publishing."""
from pathlib import Path
ROOT=Path(__file__).resolve().parents[2]
HERE=Path(__file__).parent

def transform(source,target,replacements):
    text=(ROOT/source).read_text(encoding='utf8')
    for old,new in replacements:
        assert old in text,(source,old)
        text=text.replace(old,new)
    (HERE/target).write_text(text,encoding='utf8')

transform('tools/hummer/release.mjs','release.mjs',[
    ('.verification/hummer-release','.verification/vehicle-contacts-release'),
    ("const accepted=await load(path.join(project,'docs/verification/HUMMER_GAMEPLAY.json')),core=await load(path.join(project,'.verification/hummer-r1/candidate.json'));\nneed(accepted.native_accepted&&accepted.native.passed&&accepted.dedicated_warm.report.passed&&accepted.dedicated_cold.report.passed,'H01 native and cold gates');",
     "const accepted=await load(path.join(project,'docs/verification/VEHICLE_CONTACTS.json')),roads=await load(path.join(project,'docs/verification/RD01_THREE_BUILDERS.json')),core=await load(path.join(project,'.verification/vehicle-contacts-r1/candidate.json'));\nneed(accepted.passed&&accepted.patch.passed&&accepted.native_delta.passed&&roads.passed&&core.base_sha256===roads.final_candidate.sha256,'Contact and road acceptance gates');"),
    ('2b01d441aef30497d331dd585eca22b3755219e03c79b821537e9bca4b291884','1fa3ac98f42845e0ad36077c93fc879cf48bfd65b1bc532a7255498832133d5a'),
    ('techmagic-0-1-0-alpha-42-hummer','techmagic-0-1-0-alpha-43-roads-contacts'),
    ('techmagic-0-1-0-alpha-41-direct-radio','techmagic-0-1-0-alpha-42-hummer'),
    ('.verification/direct-radio-release/client','.verification/hummer-release/client'),
    ('===42','===43'),('===41','===42'),
    ('Expected alpha41','Expected alpha42'),
    ('deliveryRelease=42','deliveryRelease=43'),('0.1.0-alpha.42','0.1.0-alpha.43'),
    ('sequence:42','sequence:43'),('sourceSequence:41','sourceSequence:42'),
    ('Hummer H01: cockpit, headlights and four seats - EREZ Dev','RD01 roads and bridges; vehicle collision response - EREZ Dev'),
    ('SIGNED_HUMMER_SEQUENCE42_READY','SIGNED_ROADS_CONTACTS_SEQUENCE43_READY'),
])
transform('tools/hummer/Publish.py','Publish.py',[
    ('.verification/hummer-release','.verification/vehicle-contacts-release'),
    ('==(41,42)','==(42,43)'),('==42','==43'),('==41','==42'),
    ('hummer-alpha42','roads-contacts-alpha43'),('sequence=42','sequence=43'),
    ('# This update retains over 2.14 GB free; no historical releases or user files are deleted.', '# Retain the standard 2 GiB reserve; historical releases and user files stay intact.'),
    ('floor=2140000000','floor=2*1024**3'),
])
transform('tools/hummer/Deploy.py','Deploy.py',[
    ('core146','core149'),('.verification/hummer-release','.verification/vehicle-contacts-release'),
    ('interstice-0.7.0-preview.145-radio-continuity.jar','interstice-0.7.0-preview.147-hummer-commands.jar'),
    ('hummer-alpha42','roads-contacts-alpha43'),
    ('021b494829adf04e7c2e287b34108d048973e945ac87e068b1efc12b05d11b01','1e2d540f2e5a57f8b282f3b824837f5c46de20079a109939a84fe9370275a6cf'),
    ("assert json.loads((ROOT/'docs/verification/HUMMER_GAMEPLAY.json').read_text(encoding='utf8'))['native_accepted']","assert json.loads((ROOT/'docs/verification/VEHICLE_CONTACTS.json').read_text(encoding='utf8'))['passed']"),
])
transform('tools/hummer/DeliveryCheck.rs','DeliveryCheck.rs',[
    ('.verification/hummer-release','.verification/vehicle-contacts-release'),
    ('techmagic-0-1-0-alpha-42-hummer','techmagic-0-1-0-alpha-43-roads-contacts'),
    ('techmagic-0-1-0-alpha-41-direct-radio','techmagic-0-1-0-alpha-42-hummer'),
    ('.verification/direct-radio-release/client','.verification/hummer-release/client'),
    ('old.sequence,41','old.sequence,42'),('manifest.sequence,42','manifest.sequence,43'),
    ('interstice-0.7.0-preview.145-radio-continuity.jar','interstice-0.7.0-preview.146-hummer-r1.jar'),
    ('"old_sequence":41,"sequence":42','"old_sequence":42,"sequence":43'),
    ('HUMMER_41_TO_42','ROADS_CONTACTS_42_TO_43'),
])
transform('tools/hummer/delivery.py','delivery.py',[
    ('.verification/hummer-release','.verification/vehicle-contacts-release'),
    ('name="hummer-delivery-check"','name="roads-contacts-delivery-check"'),
    ("['cargo',","['C:/Users/Dimon/.cargo/bin/cargo.exe',"),
])
print('ALPHA43_TOOLS_PREPARED')
