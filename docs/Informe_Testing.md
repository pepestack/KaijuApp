<br><br><br>

# KaijuApp: informe de pruebas y cobertura

**Asignatura:** DSY1105 Desarrollo de Aplicaciones Móviles. Evaluación Final Transversal 2026-2

**Sección:** 002D · **Equipo:** 03 (Grupo Vio Coders)

**Integrantes:** José Valentín Calderón González · Sebastian Andres Apablaza Perez · Sebastian Moises Navarro Gonzales

**Versión evaluada:** KaijuApp 1.0 (`versionCode 1`), rama `main` · **Fecha de ejecución:** 15-12-2026

**Resultado:** 44 de 44 pruebas unitarias aprobadas. Cobertura de líneas del código lógico: **88,9 %** (mínimo exigido: 80 %).

\pagebreak

## 1. Objetivo y alcance

Verificar con pruebas unitarias funcionales la lógica de la aplicación móvil: reglas de negocio RN-01 a RN-06, ViewModels, repositorios, manejo de errores y permisos por rol. Además se mide qué porcentaje de las líneas de esa lógica se ejecuta durante las pruebas.

**Código lógico medido** (paquetes de `cl.kaiju.kaijuapp`):

| Paquete | Contenido |
|---|---|
| `viewmodel` | `SesionViewModel`, `InventarioViewModel`, `UsuariosViewModel`, `MonsterViewModel` |
| `repository` | `InventarioRepository`, `UsuarioRepository`, `MonsterRepository` |
| `model` | Entidades, estados de pantalla y reglas puras (`CodigoBarras`, `ReglasUsuario`, `Producto.enAlerta`) |
| `data/model` | DTO del backend y de la API externa |

**Fuera de la medición, y por qué:**

| Excluido | Motivo |
|---|---|
| `ui/screen`, `ui/components`, `ui/theme`, `navigation` | Interfaz Compose: no contiene reglas de negocio y no puede ejecutarse en una prueba unitaria de JVM. Una parte se cubre con pruebas instrumentadas (sección 6) |
| `database/InventarioDao_Impl`, `KaijuDatabase_Impl` | Código que Room genera automáticamente |
| `database/DatosDePrueba.kt`, `KaijuDatabase.kt` | Datos iniciales de ejemplo y la configuración de la base, sin lógica de decisión |
| `MainActivity`, `KaijuApplication` | Arranque de la app y creación de dependencias |

Ninguna clase de lógica se excluye para subir el porcentaje: `MonsterViewModel` y `MonsterRepository` se cuentan aunque no tengan pruebas unitarias (sección 5.3).

## 2. Herramientas

| Herramienta | Versión | Uso |
|---|---|---|
| Kotest (`FunSpec`, aserciones) | 6.2.7 | Estructura y aserciones de las pruebas, sobre JUnit Platform (`useJUnitPlatform()`) |
| MockK | 1.14.12 | Dobles del Repository, del DAO, de la API Retrofit y del aviso de stock (`AvisoStock`) |
| kotlinx-coroutines-test | 1.9.0 | `StandardTestDispatcher` y `Dispatchers.setMain` para probar corrutinas y `StateFlow` |
| JUnit 4 + junit-vintage-engine | 4.13.2 / 5.13.4 | Pruebas instrumentadas de Compose |
| JaCoCo (integrado en el Android Gradle Plugin 9.4.1) | 0.8.14 | Cobertura, activada con `enableUnitTestCoverage = true` en el build `debug` |

Las pruebas unitarias no necesitan emulador ni internet: la red y la base de datos se reemplazan por dobles MockK.

## 3. Cómo ejecutarlas

- **Android Studio:** clic derecho en `app/src/test` (`cl.kaiju.kaijuapp (test)`) → **Run 'Tests in ...' with Coverage**. El panel Run muestra el resultado de las pruebas, y la ventana Coverage muestra el porcentaje de líneas por paquete.
- **Gradle (terminal):**
  - `./gradlew testDebugUnitTest` genera el reporte de resultados en `app/build/reports/tests/testDebugUnitTest/index.html`.
  - `./gradlew createDebugUnitTestCoverageReport` genera el reporte de cobertura en `app/build/reports/coverage/test/debug/index.html`. Una copia del reporte HTML va adjunta en `docs/cobertura-html/`.

\pagebreak

## 4. Casos de prueba y resultados

Las 44 pruebas pasaron. Ninguna falló ni se omitió.

### 4.1 `InventarioViewModelSpec` (reglas de movimientos): 6 pruebas

| N.º | Caso | Qué valida | Regla | Resultado |
|---|---|---|---|---|
| 1 | Una salida mayor al stock se rechaza, pero vender todo el stock sí se permite | Vender 8 con stock 5 muestra un error y no guarda nada; vender exactamente 5 es válido | RN-01 | Aprobada |
| 2 | Un ajuste sin motivo se rechaza; con motivo fija el stock contado, incluso 0 | Error sin motivo; el ajuste a 0 deja el stock en 0 y guarda el motivo sin espacios sobrantes | RN-04, RF-08 | Aprobada |
| 3 | El vendedor solo puede registrar salidas por venta | `tiposPermitidos(VENDEDOR) = [SALIDA_VENTA]`; una entrada se rechaza y nunca llega al Repository | RF-07, roles | Aprobada |
| 4 | Un producto con código repetido y precio cero se rechaza | Errores en código y precio, ninguno en los campos correctos, nada guardado | RN-02, RN-03 | Aprobada |
| 5 | Una entrada válida suma al stock y llega al Repository una sola vez | 5 + 10 = 15; el formulario se bloquea mientras guarda y se limpia al terminar | RF-06 | Aprobada |
| 6 | Avisa una sola vez al llegar al mínimo | `stockBajo` se llama al pasar de 5 a 3 (mínimo 3) y no de nuevo al pasar de 3 a 2 | RN-06, RF-09 | Aprobada |

### 4.2 `InventarioProductosSpec` (productos, catálogo y escáner): 10 pruebas

| N.º | Caso | Qué valida | Regla | Resultado |
|---|---|---|---|---|
| 7 | Un administrador crea un producto con los datos normalizados | Quita espacios, reutiliza la categoría "Poleras", convierte un detalle vacío en nulo y un UPC-A en EAN-13 | RF-05 | Aprobada |
| 8 | Solo un administrador con sesión puede guardar productos | El Encargado o un usuario nulo reciben un error y no se guarda nada | Roles | Aprobada |
| 9 | Editar no cambia el código ni pisa un stock que cambió durante la edición | El código y el stock quedan bloqueados, y se guarda el stock releído de la base (9) | RN-05 | Aprobada |
| 10 | Si el producto ya no existe, se avisa al abrir la edición y al guardarla | Mensaje "El producto ya no existe" | Errores | Aprobada |
| 11 | El formulario rechaza campos vacíos, stock negativo y códigos de barras ajenos | Error en cada campo; un código de barras duplicado se rechaza y uno vacío se acepta | RN-02, RF-05 | Aprobada |
| 12 | Escanear elige el producto; si no existe, se avisa en ese campo | Un código desconocido muestra un error; uno conocido selecciona POL-001; un escaneo fallido muestra su mensaje | Escáner | Aprobada |
| 13 | Un movimiento incompleto, sin perfil o sobre el máximo se rechaza | Formulario vacío, rol nulo, cantidad 0 y desbordamiento de `Int.MAX` | RF-06 a RF-08 | Aprobada |
| 14 | Si no se pudo guardar el movimiento, se avisa y no se pierde lo escrito | Usuario nulo, stock cambiado (el DAO responde false) y excepción genérica | Errores, RN-05 | Aprobada |
| 15 | El catálogo filtra por texto y categoría, pero las alertas abarcan todo el inventario | Los filtros se combinan; `productosEnAlerta` ignora los filtros | RF-02, RF-03, RF-09 | Aprobada |
| 16 | El historial del detalle es el del producto pedido | `historialDe` delega en el Repository | RF-04 | Aprobada |

### 4.3 `SesionViewModelSpec` (inicio de sesión): 6 pruebas

| N.º | Caso | Qué valida | Regla | Resultado |
|---|---|---|---|---|
| 17 | Los datos mal escritos se marcan en su campo sin llamar al backend | Correo vacío o inválido; el error se borra al escribir; el Repository no se llama | RF-01 | Aprobada |
| 18 | Un ingreso correcto activa al usuario y borra la contraseña del estado | Normaliza el correo, ignora el doble toque y deja `rolActivo = ADMINISTRADOR` | RF-01 | Aprobada |
| 19 | Un 401 no revela qué campo falló | Solo muestra `errorCredenciales`, que se borra al editar | Seguridad | Aprobada |
| 20 | Un 400 marca el campo; sin detalles se muestra el mensaje general | Errores por campo o `errorGeneral` (500) | Errores | Aprobada |
| 21 | Los problemas que no son de un campo se muestran como error general | Mensajes para 429, `IOException` y `JsonParseException` | Errores | Aprobada |
| 22 | Cerrar sesión borra el token y deja el login vacío | Se llama a `cerrarSesion` y el estado vuelve al inicial | Sesión | Aprobada |

### 4.4 `UsuariosViewModelSpec` (CRUD de usuarios): 9 pruebas

| N.º | Caso | Qué valida | Resultado |
|---|---|---|---|
| 23 | La lista se pide una vez por sesión y solo se recarga a pedido | Una sola carga; una carga simultánea se ignora | Aprobada |
| 24 | Si falla la recarga se conserva la lista y cada error tiene su mensaje | Mensajes para 401, 403, 500, IO, JSON y otros errores | Aprobada |
| 25 | Un formulario vacío marca todos los campos y escribir borra el error | Cuatro errores, que se borran uno a uno | Aprobada |
| 26 | Valida los límites de largo y el formato del correo | Nombre de 100 caracteres aceptado y de 101 rechazado; contraseña de 4 a 10; formato y largo del correo | Aprobada |
| 27 | Crear envía los datos normalizados una sola vez y agrega el usuario en orden | Quita espacios y pasa a minúsculas; ignora el doble toque; mantiene la lista ordenada por id | Aprobada |
| 28 | Editar sin contraseña no la cambia y reemplaza al usuario en la lista | Envía `contrasena = null` cuando no se escribe una | Aprobada |
| 29 | Un rechazo del backend va al campo que falló, o si no al mensaje general | 409 con detalle va al campo; sin detalle o IO va al mensaje; el formulario se conserva | Aprobada |
| 30 | Eliminar quita al usuario de la lista solo si el backend lo acepta | Un 409 sobre la propia cuenta conserva la lista; eliminar a otro lo quita; el doble toque se ignora | Aprobada |
| 31 | Al cerrar sesión no queda nada para el siguiente perfil | `limpiar` reinicia el estado y la lista se vuelve a pedir | Aprobada |

### 4.5 `UsuarioRepositorySpec` (Retrofit y backend): 7 pruebas

| N.º | Caso | Qué valida | Resultado |
|---|---|---|---|
| 32 | Iniciar sesión guarda el token y copia al usuario en Room | La petición es correcta, el usuario se guarda con upsert y `listar` usa "Bearer abc" | Aprobada |
| 33 | Sin sesión, o después de cerrarla, no se llama al backend | Lanza `ErrorBackend(401)` y la API no se llama | Aprobada |
| 34 | Crear y actualizar envían el rol con el texto del backend | Envía "Vendedor" o "Encargado de inventario", contraseña nula al editar, y copia en Room | Aprobada |
| 35 | Un error HTTP se traduce a `ErrorBackend` con el mensaje de cada campo | Un 400 entrega el mensaje y el mapa de `detalles` | Aprobada |
| 36 | Si el error no trae el JSON esperado se usa un mensaje genérico | Un 502 con cuerpo HTML o vacío entrega "HTTP 502" | Aprobada |
| 37 | Eliminar acepta el 204 y convierte un rechazo en `ErrorBackend` | 204 es éxito; 409 entrega el mensaje del backend | Aprobada |
| 38 | Un rol desconocido se rechaza y no queda sesión ni copia en Room | Con "Gerente" lanza un error, no guarda nada y el siguiente `listar` da 401 | Aprobada |

### 4.6 `InventarioRepositorySpec` (Room): 4 pruebas

| N.º | Caso | Qué valida | Resultado |
|---|---|---|---|
| 39 | Un producto nuevo con stock crea también su entrada inicial; con stock 0, no | Una ENTRADA "Stock inicial" si el stock es mayor que 0; ninguna si es 0 | Aprobada |
| 40 | Actualizar informa si el producto todavía existía | 1 fila actualizada da true; 0 filas dan false | Aprobada |
| 41 | Registrar un movimiento pasa el stock esperado al DAO y devuelve su respuesta | Envía `stockEsperado` y `nuevoStock` al DAO (concurrencia optimista) | Aprobada |
| 42 | Las consultas entregan lo que hay en Room | Todas las consultas y Flows delegan en el DAO | Aprobada |

### 4.7 `CodigoBarrasSpec` (regla pura): 2 pruebas

| N.º | Caso | Qué valida | Resultado |
|---|---|---|---|
| 43 | Un UPC-A de 12 dígitos se guarda como EAN-13 con un 0 adelante | Normaliza quitando espacios; normalizar dos veces da lo mismo | Aprobada |
| 44 | Un código inválido se rechaza | Dígito verificador incorrecto, 11 o 14 dígitos, letras o vacío | Aprobada |

![Figura 1: Reporte de resultados de Gradle, 44 pruebas, 0 fallas, 100 % de éxito](capturas/fig24-resultados-pruebas.png){w=560}

\pagebreak

## 5. Cobertura

### 5.1 Cobertura de líneas del código lógico

| Paquete | Líneas cubiertas | Líneas totales | Cobertura de líneas | Cobertura de ramas |
|---|---:|---:|---:|---:|
| `model` | 124 | 131 | 94,7 % | 100 % |
| `viewmodel` | 387 | 445 | 87,0 % | 85 % |
| `repository` | 67 | 73 | 91,8 % | 52 % |
| `data/model` | 5 | 7 | 71,4 % | sin ramas |
| **Total del código lógico** | **583** | **656** | **88,9 %** | |

El total se calcula con las líneas, no promediando porcentajes: 583 ÷ 656 × 100 = 88,9 %. **Cumple el mínimo de 80 %.**

**Medición más estricta:** si además se cuentan los clientes Retrofit (`data/remote`, 12 líneas) y el notificador (`notificaciones`, 17 líneas), el resultado es 583 ÷ 685 × 100 = **85,1 %**, que también supera el mínimo.

**Proyecto completo**, incluyendo la interfaz y el código que genera Room: 583 de 3.332 líneas (17,5 %). La diferencia viene de las pantallas Compose y el código generado, que quedan fuera del alcance definido en la sección 1.

![Figura 2: Reporte de cobertura de JaCoCo por paquete](capturas/fig23-cobertura-jacoco.png){w=600}

![Figura 3: Ventana Coverage de Android Studio](capturas/fig25-ventana-coverage.png){w=600}

La ventana Coverage de Android Studio usa su propio medidor (IntelliJ), que cuenta las líneas ejecutables de otra forma que JaCoCo. Por eso sus cifras difieren un poco, aunque las dos superan el 80 %. Según Android Studio, `model`, `viewmodel` y `repository` suman 589 de 640 líneas (**92,0 %**). Si se agrega el paquete `data` completo (DTO y clientes Retrofit), son 594 de 659 (**90,1 %**). Este informe usa como cifra oficial la de JaCoCo (88,9 %), que es la más conservadora.

### 5.2 Detalle por clase lógica

| Clase | Líneas | Cobertura |
|---|---:|---:|
| `UsuarioRepository` | 44 / 44 | 100 % |
| `InventarioRepository` | 23 / 23 | 100 % |
| `InventarioViewModel` | 222 / 227 | 97,8 % |
| `UsuariosViewModel` | 117 / 126 | 92,9 % |
| `SesionViewModel` | 48 / 53 | 90,6 % |
| `CodigoBarras`, `Producto`, `ReglasUsuario`, `Usuario`, `Movimiento` y los estados `*Estado` | todas | 100 % |
| `MonsterViewModel` | 0 / 39 | 0 % |
| `MonsterRepository` | 0 / 6 | 0 % |
| `MonsterUiState` | 0 / 7 | 0 % |
| `MonsterDto` | 0 / 2 | 0 % |

### 5.3 Líneas no cubiertas y por qué

- **Easter egg de la API externa** (`MonsterViewModel`, `MonsterRepository`, `MonsterUiState`): 52 líneas en total. No tiene pruebas unitarias. Su comportamiento en pantalla (error, botón Reintentar y estado de carga) se verifica con la prueba instrumentada `TarjetaMonstruoTest`. Es la principal mejora pendiente: agregar un `MonsterViewModelSpec` con MockK podría llevar la cobertura de lógica cerca del 97 %.
- **`InventarioViewModel`, `SesionViewModel` y `UsuariosViewModel`:** las líneas sin cubrir son los bloques `catch (CancellationException) { throw e }`, que solo relanzan la cancelación de una corrutina, y las fábricas `companion object factory`, que usa Android para crear el ViewModel. Ninguna regla de negocio queda sin ejecutar.
- **Ramas de `repository` (52 %):** 16 de las 22 ramas que faltan están en la validación de la respuesta del monstruo (`MonsterRepository`). Las otras 4 son combinaciones de cuerpos de error HTTP en `UsuarioRepository`.

\pagebreak

## 6. Pruebas instrumentadas (complementarias)

Están en `app/src/androidTest` y se ejecutan en un emulador o teléfono con clic derecho → Run. No forman parte de la cobertura unitaria.

| Prueba | Qué valida | Regla |
|---|---|---|
| `TarjetaProductoTest` | La tarjeta de un producto con stock justo en el mínimo muestra su nombre, categoría, cantidad y "Stock bajo", y responde al toque. Si el stock sube por sobre el mínimo, cambia a "Stock suficiente" | RF-02, RF-04, RF-09, RN-06 |
| `TarjetaMonstruoTest` | La tarjeta del easter egg muestra el error de conexión y el botón Reintentar. Al tocarlo pasa a "Buscando tu mvp..." y desaparecen el error y el botón | API externa |

## 7. Aporte de las pruebas a la calidad

- **Estabilidad:** las pruebas de concurrencia (stock esperado, doble toque, carga simultánea) aseguran que una acción repetida o simultánea no duplique movimientos ni deje el stock inconsistente.
- **Seguridad:** comprueban que el Vendedor no puede registrar entradas, que solo un Administrador guarda productos, que un 401 no revela qué dato estaba mal, que sin sesión no se llama al backend y que un rol desconocido no abre una sesión.
- **Confiabilidad:** cada error de red, HTTP o JSON tiene un mensaje claro y conserva lo que la persona escribió, y las reglas RN-01 a RN-06 se verifican en cada ejecución.
- **Mantenibilidad:** como los ViewModels dependen de interfaces y se prueban con MockK, un cambio que rompa una regla hace fallar su prueba antes de llegar al teléfono.

## 8. Evidencias adjuntas

| Evidencia | Ubicación |
|---|---|
| Reporte HTML de cobertura (JaCoCo) | `docs/cobertura-html/index.html` (en el repositorio y en la carpeta de Drive) |
| Reporte HTML de resultados | Se genera con `./gradlew testDebugUnitTest` en `app/build/reports/tests/testDebugUnitTest/` |
| Figura 1: resultados de las pruebas | Sección 4 |
| Figura 2: cobertura por paquete | Sección 5.1 |
| Figura 3: ventana Coverage de Android Studio | Sección 5.1 |
