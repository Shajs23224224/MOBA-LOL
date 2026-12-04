# Firmas y actualizaciones de AION

**APK oficial:** `org.aion.mobile`, siempre con el mismo certificado y un
`versionCode` superior al de la versión instalada.

**APK TEST:** `org.aion.mobile.test`, un paquete independiente. No es una
actualización de AION. Puede usar una firma temporal y requiere instalación
limpia cuando cambia esa firma.

La compilación oficial de la rama `aion-cals-0440` falla si faltan los
secretos `AION_SIGNING_KEY_B64` y `AION_SIGNING_PASSWORD` o si el
certificado no coincide con `AION_SIGNING_CERT_SHA256`. El flujo de CI
verifica el identificador del paquete y el certificado antes de publicar.

## Registro inicial (propietario del repositorio)

En un equipo de confianza con Java, OpenSSL y GitHub CLI, autentícate con
`gh auth login`, clona el repositorio y ejecuta desde la raíz:

```bash
bash android/setup-signing.sh
```

El script registra solamente la clave persistente en los secretos de GitHub,
comprueba que coincida con una huella registrada anteriormente y lanza
la compilación oficial. Guarda la copia de seguridad privada
`~/.local/share/aion-signing/` (o el directorio bajo `XDG_DATA_HOME`).
No subas este directorio a Git y no compartas la contraseña.

Si una instalación existente fue firmada con una clave temporal cuya clave
privada no se conservó, **no es posible actualizarla conservando sus datos
con una firma diferente**. Exporta primero los datos que la aplicación permita
exportar; una instalación limpia con la nueva clave será necesaria una sola vez.
No desinstales antes de disponer de la APK oficial verificada.

En adelante, mantén el mismo certificado y aumenta el código de versión
de cada actualización. No reemplaces o regeneres la clave ante un error.
