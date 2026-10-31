"""Derive the established signed client-only delivery gates without weakening them."""
from pathlib import Path
root=Path(__file__).resolve().parents[2]
s=(root/'tools/release_menu_branding.mjs').read_text(encoding='utf8')
s=s.replace('menu-branding-release','vehicle-ui-release').replace('menu-native-r4','vehicle-native-r5').replace('menu-validation.json','vehicle-validation.json').replace('menu-fixture.json','vehicle-fixture.json')
s=s.replace("native.passed&&native.real_resource_reload&&native.cold_loading_captured&&native.reload_error_delivered_once&&native.official_server_visible&&native.loading_vanilla_fallback&&native.keyboard_focus_traversal&&native.narrow_gui_width<420", "native.passed&&native.dh_loaded&&native.real_eitan_and_skat_sable_bodies&&native.eitan_original_network_actions&&native.skat_original_network_action&&native.native_discord_driver_ack&&native.native_presence_disabled&&native.native_basic_presence_reconnect&&native.held_driving_keys_preserved&&native.narrow_gui_width<420")
s=s.replace('client-ui-0.2.0.jar','client-ui-0.3.0.jar').replace('client-ui-0.1.0.jar','client-ui-0.2.0.jar')
s=s.replace('avatar-pk03-release/client','menu-branding-release/client')
s=s.replace('sequence===36','sequence===37').replace('sequence===35','sequence===36').replace('sequence:36','sequence:37').replace('sourceSequence:35','sourceSequence:36')
s=s.replace('alpha.35','alpha.36').replace('alpha.36\'','alpha.37\'').replace('alpha-35-avatars','alpha-36-branding').replace("releaseId:'techmagic-0-1-0-alpha-36-branding'","releaseId:'techmagic-0-1-0-alpha-37-vehicle-ui'")
s=s.replace('deliveryRelease===35','deliveryRelease===36').replace('deliveryRelease=36','deliveryRelease=37').replace('SEQUENCE36','SEQUENCE37')
s=s.replace("'Expected alpha.37'","'Expected alpha.36'")
s=s.replace("const candidate=", "const component=await load(path.join(project,'.verification/discord-rp-r1/component/proof.json')),settings=await load(path.join(stage,'settings.json'));\nrequireCondition(component.passed&&component.windows_desktop_discord_acknowledged&&component.cleared_after_check&&component.layout_cases===48&&settings.passed&&settings.audio_survived_native_client&&settings.owner_source_sha256_unchanged,'Presence, layout and preference gates required');\nconst candidate=")
# Descriptor text is source UTF-8, unrelated metadata is otherwise inherited.
start=s.index("description:");end=s.index(',tag:server.tag',start)
s=s[:start]+"description:'Новые панели Эйтана и Ската · Discord Rich Presence · EREZ Dev'"+s[end:]
(root/'tools/release_vehicle_ui.mjs').write_text(s,encoding='utf8')
s=(root/'tools/publish_menu_branding.py').read_text(encoding='utf8').replace('menu-branding-release','vehicle-ui-release').replace('menu-branding-','vehicle-ui-').replace("proof['sourceSequence']==35 and proof['sequence']==36","proof['sourceSequence']==36 and proof['sequence']==37").replace("native['passed'] and native['real_resource_reload'] and native['cold_loading_captured']","native['passed'] and native['real_eitan_and_skat_sable_bodies'] and native['native_discord_driver_ack']").replace('SEQUENCE36','SEQUENCE37')
s=s.replace('.read_text()',".read_text(encoding='utf8')")
(root/'tools/publish_vehicle_ui.py').write_text(s,encoding='utf8')
s=(root/'tools/menu-ui-smoke/DeliveryCheck.rs').read_text(encoding='utf8').replace('menu-branding-release','vehicle-ui-release').replace('avatar-pk03-release/client','menu-branding-release/client').replace('alpha-35-avatars','alpha-36-branding').replace('client-ui-0.2.0.jar','client-ui-0.3.0.jar').replace('client-ui-0.1.0.jar','client-ui-0.2.0.jar').replace('sequence,36','sequence,37').replace('sequence,35','sequence,36').replace('"old_sequence":35,"sequence":36','"old_sequence":36,"sequence":37').replace('MENU_35_TO_36','VEHICLE_36_TO_37')
s=s.replace('brandedMenu=false\\n','brandedMenu=false\\nvehicleUi=false\\ndiscordPresence=false\\n')
(root/'tools/vehicle-ui-smoke/DeliveryCheck.rs').write_text(s,encoding='utf8')
s=(root/'tools/menu-ui-smoke/delivery.py').read_text(encoding='utf8').replace('menu-branding-release','vehicle-ui-release').replace('menu-delivery-check','vehicle-delivery-check')
(root/'tools/vehicle-ui-smoke/delivery.py').write_text(s,encoding='utf8')
print('Vehicle client-only release and real Installer tools prepared')
