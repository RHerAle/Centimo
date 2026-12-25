# Contribuir a Céntimo / Contributing to Céntimo

Gracias por tu interés en mejorar **Céntimo**. Al ser un proyecto de código abierto distribuido bajo **GNU AGPL-3.0** (con excepción adicional de la Sección 7 para Google Play Services / Google ML Kit), cualquier contribución externa se rige por las normas y el acuerdo de contribución (CLA) descritos a continuación.

---

## 1. Acuerdo de Contribución (Individual Contributor License Agreement — CLA)

Para que el proyecto pueda distribuir legalmente APKs compilados enlazados con Google Play Services / Google ML Kit (evitando que se retire la excepción de la Sección 7 en archivos individuales) y para que el mantenedor principal pueda mantener la sostenibilidad y licenciamiento del proyecto a largo plazo:

Al enviar un Pull Request, parche o contribución de código, documentación o activos a este repositorio, declaras y aceptas que:

1. **Originalidad y derechos:** Tu contribución es obra original tuya (o tienes autorización legal plena para aportarla) y no infringe derechos de autor, patentes ni confidencialidad de terceros.
2. **Licencia perpetua al proyecto:** Concedes a **Ricardo Heredia Alessandrello** (y a los sucesores o cesionarios designados del proyecto Céntimo) una licencia perpetua, mundial, no exclusiva, gratuita, libre de regalías e irrevocable (incluyendo licencia de patentes aplicable a tu contribución) para usar, reproducir, modificar, preparar obras derivadas, distribuir (incluyendo enlazado con Google Play Services y Google ML Kit bajo la excepción de la Sección 7 de la AGPL-3.0) y sublicenciar tu contribución bajo **GNU AGPL-3.0** o bajo cualquier otra licencia comercial o de código abierto que el mantenedor determine para el proyecto.
3. **Conservas tu autoría:** Tú sigues siendo propietario del copyright de tu contribución; únicamente concedes la licencia anterior al proyecto.
4. **Sin garantía:** Salvo lo declarado en el punto 1, aportas tu contribución «tal cual» (*AS IS*), sin garantías expresas ni implícitas.

Para aceptar este CLA de forma explícita, incluye la siguiente línea en la descripción de tu Pull Request:

> `I have read and agree to the CLA in CONTRIBUTING.md.`

---

## 2. Requisitos técnicos antes de abrir un Pull Request

- **Privacidad absoluta:** Nunca incluyas tickets reales, fotos personales, nombres de tiendas/direcciones privadas, CIFs, claves OAuth, `keystore.properties` ni rutas locales (`/home/...`, `/Users/...`) en el código ni en los tests. Todos los tests deben usar datos 100 % sintéticos.
- **Mínima complejidad:** Prefiere cambios pequeños, enfocados y fáciles de auditar. Evita añadir dependencias nuevas sin justificar primero su impacto en el tamaño del APK (`arm64-v8a`) y compatibilidad de licencias.
- **Compilación y tests obligatorios (JDK 17):**
  ```bash
  ./gradlew testDebugUnitTest
  ./gradlew assembleRelease
  ```
- **Cambios nativos (`app/src/main/cpp/`):** Si modificas JNI o `llama.cpp`, documenta el commit exacto de `llama.cpp` y verifica la compilación ARM64 con `scripts/build_native_llama.sh`.
- **Atribución de terceros:** Si introduces una dependencia o modelo nuevo, añade su licencia y aviso correspondiente en [`NOTICE`](NOTICE).

---

## 3. Flujo recomendado

1. Para cambios grandes o nuevas funcionalidades (especialmente funciones de red o cambios de arquitectura), abre primero un Issue describiendo el problema y la propuesta.
2. Crea una rama limpia por tema desde `main` (`fix/...` o `feat/...`).
3. Abre un Pull Request conciso explicando qué cambia, cómo se ha probado (tests unitarios y, si aplica, dispositivo Android) y confirmando la aceptación del CLA.
