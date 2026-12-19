# SpoofControl

UI administrativa mínima para habilitar el perfil Pixel XL nativo para Google Photos. Depende del AIDL oculto `com.android.internal.spoof.ISpoofManager`, el servicio `spoof_manager` y el permiso `MANAGE_NATIVE_SPOOF` de nivel `signature`.

`Android.bp` instala la app como `privileged` en `system_ext/priv-app`. La app solo solicita un permiso signature; por ello no necesita grant en allowlist privapp. No se declara `prebuilt_etc` ni `required`: no hay XML de permisos que instalar, y el XML de referencia se conserva intencionalmente vacío.

La categoría IA `com.android.settings.category.ia.system` está confirmada por `CategoryKey.java` en `packages/SettingsLib/src/com/android/settingslib/drawer:50`. Los getters de `TargetUser`/`getUserIdentifier`/`onUserStopped` corresponden a `SystemService.java:156/227/597` en los pins indicados. `system_server` es `coredomain` y puede leer `default_prop` (`private/property_contexts:163`, `private/coredomain.te:38`).

El módulo `Android-Apache-2.0` está referenciado globalmente en el `Android.bp`; la existencia y licencia efectiva global deben comprobarse en el checkout raw del pin antes de integrar. Compilación y validación en dispositivo pendientes.
