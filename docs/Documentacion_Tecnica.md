<br><br><br>

# KaijuApp: gestión y trazabilidad de inventario

## Documentación técnica final

**Asignatura:** DSY1105 Desarrollo de Aplicaciones Móviles. Evaluación Final Transversal 2026-2

**Sección:** 002D

**Equipo:** 03 (Grupo Vio Coders)

**Integrantes:**

- José Valentín Calderón González
- Sebastian Andres Apablaza Perez
- Sebastian Moises Navarro Gonzales

**Versión de la aplicación:** 1.0 (`versionCode 1`)

**Fecha:** 16-12-2026

**Repositorios:**

- App móvil: https://github.com/pepestack/KaijuApp
- Backend de usuarios: https://github.com/pepestack/Sonido-Vivo-Backend
- Backend de la API externa: https://github.com/Sebastiana-pablaza/Easter-egg-KaijuApp

\pagebreak

## Índice

1. Contexto y alcance
2. Roles y seguridad
3. Arquitectura
4. Persistencia local
5. Backend y API externa
6. Interfaz, navegación y recursos nativos
7. Ejecución e instalación
8. Testing
9. Trabajo colaborativo

Anexo: índice de figuras

\pagebreak

## 1. Contexto y alcance

### 1.1 Problema

Kaiju se dedica al comercio, los servicios y la gestión de productos. Necesita controlar mejor su inventario y saber qué movimiento cambió el stock de cada producto, cuándo lo hizo y quién lo registró. Antes de esta aplicación no había un registro que dejara rastro de las entradas, salidas y ajustes.

### 1.2 Objetivo

Construir el MVP de una aplicación Android de control de inventario con tres perfiles. El rol de cada persona lo entrega el backend de usuarios. Los productos y sus movimientos se guardan en el teléfono con Room/SQLite, y la app consume además una API pública externa, separada de los datos propios.

### 1.3 Requerimientos funcionales y trazabilidad

| ID | Requerimiento | Pantalla | Clases principales | Pruebas unitarias |
|---|---|---|---|---|
| RF-01 | Inicio de sesión con correo y contraseña contra el backend; el rol define menú y permisos | `PantallaLogin` | `SesionViewModel`, `UsuarioRepository`, `UsuarioApi` | `SesionViewModelSpec`, `UsuarioRepositorySpec` |
| RF-02 | Catálogo con nombre, código, categoría, precio y cantidad | `PantallaCatalogo` | `InventarioViewModel.estadoCatalogo` | `InventarioProductosSpec` |
| RF-03 | Búsqueda por nombre o código y filtro por categoría | `PantallaCatalogo` | `InventarioViewModel` (`crearEstado`) | `InventarioProductosSpec` |
| RF-04 | Detalle con historial ordenado del más reciente al más antiguo | `PantallaDetalleProducto` | `InventarioDao.observarHistorial` | `InventarioProductosSpec`, `InventarioRepositorySpec` |
| RF-05 | Crear y editar productos con formulario validado | `PantallaFormularioProducto` | `InventarioViewModel.guardarProducto`, `InventarioRepository` | `InventarioProductosSpec`, `InventarioRepositorySpec` |
| RF-06 | Registrar entradas | `PantallaMovimiento` | `InventarioViewModel.registrarMovimiento` | `InventarioViewModelSpec` |
| RF-07 | Registrar salidas por venta o consumo según el perfil | `PantallaMovimiento` | `InventarioViewModel.tiposPermitidos` | `InventarioViewModelSpec` |
| RF-08 | Ajustes de inventario con motivo | `PantallaMovimiento` | `InventarioViewModel` (AJUSTE fija el stock contado) | `InventarioViewModelSpec` |
| RF-09 | Productos con stock bajo y pantalla de alertas | `PantallaAlertas`, `TarjetaProducto` | `Producto.enAlerta`, `NotificadorStock` | `InventarioViewModelSpec`, `InventarioProductosSpec`, `TarjetaProductoTest` (instrumentada) |
| RF-10 | Persistencia local al cerrar y volver a abrir la app | Todas | `KaijuDatabase`, `InventarioDao` | Verificación manual (Figura 22) y evidencia SQLite (sección 4.5) |
| Propio | CRUD de usuarios del backend (solo Administrador) | `PantallaUsuarios`, `PantallaFormularioUsuario` | `UsuariosViewModel`, `UsuarioRepository` | `UsuariosViewModelSpec`, `UsuarioRepositorySpec` |
| Propio | Lectura de códigos de barras (EAN-13 / UPC-A) | Formulario de producto, Movimiento | `CodigoBarras`, `EscanerCodigoBarras` | `CodigoBarrasSpec`, `InventarioProductosSpec` |
| Propio | API externa (easter egg de Ragnarok Online) | `PantallaMovimiento`, `TarjetaMonstruo` | `MonsterViewModel`, `MonsterRepository`, `MonsterApi` | `TarjetaMonstruoTest` (instrumentada) |

### 1.4 Reglas de negocio

| ID | Regla | Dónde se aplica | Prueba |
|---|---|---|---|
| RN-01 | Una salida no puede dejar el stock bajo cero | `InventarioViewModel.validarMovimiento`; además el `UPDATE` del DAO exige `nuevoStock >= 0` | `InventarioViewModelSpec` "RN-01" |
| RN-02 | Precio mayor que cero y stock mínimo no negativo | `InventarioViewModel.validarFormularioProducto` | `InventarioViewModelSpec` "RN-02 y RN-03", `InventarioProductosSpec` |
| RN-03 | Código de producto obligatorio y único | Validación del formulario y clave primaria `Producto.codigo` | `InventarioViewModelSpec` "RN-02 y RN-03" |
| RN-04 | El ajuste exige un motivo | `InventarioViewModel.validarMovimiento` | `InventarioViewModelSpec` "RN-04" |
| RN-05 | Los movimientos no se editan ni se borran; editar un producto no cambia su stock | El DAO no tiene `UPDATE` ni `DELETE` de movimientos; `actualizarDatosProducto` no toca `stockActual`; transacciones Room | `InventarioProductosSpec` "RN-05" |
| RN-06 | Un producto entra en alerta cuando stock ≤ stock mínimo | `Producto.enAlerta`, aviso solo al pasar a alerta | `InventarioViewModelSpec` "RN-06", `TarjetaProductoTest` |

\pagebreak

## 2. Roles y seguridad

### 2.1 Perfiles

Los roles se definen en `model/Usuario.kt` (`enum class Rol`): `ADMINISTRADOR`, `ENCARGADO_INVENTARIO` y `VENDEDOR`. El backend envía el nombre del rol como texto ("Administrador", "Encargado de inventario", "Vendedor"), y `Rol.desdeBackend` lo convierte al enum. Si el backend responde un rol desconocido, el inicio de sesión se rechaza y la app no deja ninguna sesión abierta.

### 2.2 Matriz de permisos

| Operación | Administrador | Encargado de inventario | Vendedor |
|---|:---:|:---:|:---:|
| Ver catálogo, búsqueda y detalle con historial | Sí | Sí | Sí |
| Registrar entrada | Sí | Sí | No |
| Registrar salida por venta | Sí | Sí | Sí |
| Registrar salida por consumo | Sí | Sí | No |
| Registrar ajuste (con motivo) | Sí | Sí | No |
| Ver pestaña de alertas y recibir notificaciones | Sí | Sí | No |
| Crear y editar productos | Sí | No | No |
| Listar, crear, editar y eliminar usuarios | Sí | No | No |

Los permisos se controlan en tres capas, porque ocultar botones no basta:

1. **Interfaz:** `AppNavHost` arma la barra inferior según el rol activo. Solo el Administrador ve las pestañas Usuarios y "Nuevo producto", y el Vendedor no ve Alertas (Figuras 3, 6 y 12).
2. **ViewModel:** `InventarioViewModel.tiposPermitidos(rol)` deja al Vendedor solo `SALIDA_VENTA`, y cualquier otro tipo se rechaza con "Tu perfil no permite este movimiento". Guardar un producto exige un Administrador con sesión activa ("Solo un administrador activo puede guardar productos").
3. **Backend:** las rutas `/api/v1/kaiju/usuarios` usan los middlewares `autenticarKaiju` y `autorizar("Administrador")`. Sin token o con un token inválido responden `401`, y con otro rol responden `403`, aunque la petición se haga fuera de la app.

### 2.3 Autenticación y flujo de sesión

1. El usuario ingresa su correo y contraseña. `SesionViewModel` normaliza el correo (`trim().lowercase()`) y lo valida localmente: no puede estar vacío, debe tener formato de correo y como máximo 100 caracteres. Si algo falla, el backend no se llama.
2. `UsuarioRepository.iniciarSesion` envía `POST /api/v1/kaiju/auth/login` con Retrofit.
3. El backend compara la contraseña con su hash bcrypt y responde `{ accessToken, usuario }`. El `accessToken` es un JWT HS256 con vencimiento, y el `usuario` incluye su rol.
4. La app toma el rol de la respuesta autenticada, guarda el token **solo en memoria** (no en disco) y copia id, nombre y rol del usuario en Room. Esa copia sirve para mostrar quién registró cada movimiento.
5. La navegación pasa al Catálogo, y el menú se ajusta al rol (Figuras 3, 6 y 12).
6. **Cerrar sesión** borra el token, limpia los formularios y la lista de usuarios, y vuelve al login. Para cambiar de perfil se cierra sesión y se ingresa con otra cuenta. Si el Administrador cambia el rol de una cuenta en el backend, el rol nuevo rige desde el siguiente inicio de sesión.
7. Credenciales inválidas: el backend responde `401` con el mismo mensaje tanto si el correo no existe como si la contraseña es incorrecta o la cuenta está desactivada. La app muestra "Correo o contraseña incorrectos" sin decir qué campo falló (Figura 2). Un `429` muestra "Demasiados intentos".

![Figura 1: Pantalla de inicio de sesión](capturas/fig01-login.png){w=220} ![Figura 2: Credenciales inválidas rechazadas con un mensaje claro](capturas/fig02-login-rechazado.png){w=220}

### 2.4 Cuentas de demostración

Son cuentas ficticias, creadas con `npm run db:seed` en el backend: `admin.kaiju@duoc.cl` (Administrador), `encargado.kaiju@duoc.cl` (Encargado de inventario) y `vendedor.kaiju@duoc.cl` (Vendedor). Las contraseñas se entregan al docente por un canal seguro y no se incluyen en este documento.

### 2.5 Otras medidas de seguridad

- La URL del backend se configura en `local.properties` (`kaiju.api.url`), un archivo que no se sube al repositorio.
- `network_security_config.xml` solo permite HTTP sin cifrar hacia `10.0.2.2` y `localhost` (desarrollo local). Todo el resto del tráfico, incluido el backend desplegado en AWS Lambda y la API externa, va por HTTPS.
- Las contraseñas de la llave de firma viven en `keystore.properties`, que está en `.gitignore`.
- La API key de Divine Pride se queda en el servidor Spring Boot y nunca llega a la app.

\pagebreak

## 3. Arquitectura

### 3.1 Diagrama de componentes

![Figura 0: Diagrama de componentes de KaijuApp y sus servicios](capturas/fig00-arquitectura.png){w=620}

### 3.2 Patrón MVVM y responsabilidades

| Capa | Paquete | Responsabilidad |
|---|---|---|
| Vista | `ui/screen`, `ui/components`, `ui/theme`, `navigation` | Pantallas en Jetpack Compose que observan `StateFlow` y envían eventos. No contienen reglas de negocio. `AppNavHost` define las rutas y la barra inferior según el rol |
| ViewModel | `viewmodel` | Validaciones, reglas RN-01 a RN-06, permisos por rol, manejo de excepciones y estado de pantalla inmutable (`model/*Estado`). Sobrevive a la rotación |
| Modelo | `model` | Entidades Room (`Producto`, `Movimiento`, `Usuario`), estados de UI y reglas puras (`CodigoBarras`, `ReglasUsuario`) |
| Repository | `repository` | Única puerta de acceso a datos. `InventarioRepository` usa Room, `UsuarioRepository` usa el backend y Room, `MonsterRepository` usa la API externa. Convierte los errores HTTP en `ErrorBackend` |
| Datos locales | `database` | `KaijuDatabase`, `InventarioDao` y los datos de prueba iniciales |
| Datos remotos | `data/remote`, `data/model` | Interfaces Retrofit, clientes OkHttp y DTO |
| Recursos nativos | `notificaciones`, `ui/components/EscanerCodigoBarras.kt` | Notificaciones de stock bajo y escáner de códigos de barras |

La dependencia va siempre hacia abajo: Vista → ViewModel → Repository → Room/Retrofit. Gracias a esto los ViewModel y Repository se prueban con dobles (MockK) sin emulador.

### 3.3 Tecnologías

Kotlin, Jetpack Compose (BOM 2026.02.01), Navigation Compose 2.9.8, Room 2.8.5 (KSP), Retrofit 3.0.0 con Gson, OkHttp, Coil 3.3.0, Google Code Scanner 16.1.0, AGP 9.4.1, `minSdk 24`, `targetSdk 37`.

### 3.4 Control de versiones y planificación

El código está en GitHub (https://github.com/pepestack/KaijuApp). Cada integrante trabaja en su propia rama y los cambios entran a `main` mediante pull requests. Las tareas se planifican en Trello (https://trello.com/b/o9dSc8Fp/kaijuapp). Los aportes de cada integrante están en la sección 9.

\pagebreak

## 4. Persistencia local

### 4.1 Base de datos

`KaijuDatabase` (archivo `kaiju.db`, versión 2) usa Room como capa de acceso a SQLite en el dispositivo. La migración `MIGRACION_1_2` agrega la columna `codigoBarras` y su índice único sin borrar datos. Los usuarios y sus roles viven en el backend; el inventario y su trazabilidad viven en Room.

### 4.2 Entidades

| Entidad (tabla) | Clave primaria | Campos | Restricciones |
|---|---|---|---|
| `Producto` (`productos`) | `codigo` (texto) | `nombre`, `descripcion`, `categoria`, `tipo`, `precio`, `stockActual`, `stockMinimo`, `detalle`, `codigoBarras` | Índice único sobre `codigoBarras` (admite varios nulos). `enAlerta = stockActual <= stockMinimo` se calcula y no se guarda |
| `Movimiento` (`movimientos`) | `id` autoincremental | `codigoProducto`, `tipo` (`ENTRADA`, `SALIDA_VENTA`, `SALIDA_CONSUMO`, `AJUSTE`), `cantidad`, `motivo`, `fecha`, `usuario` | Se relaciona con `productos.codigo` y `usuarios.id` por código (relación lógica) |
| `Usuario` (`usuarios`) | `id` | `nombre`, `rol` | Copia local del backend, solo para mostrar quién registró cada movimiento |

Relaciones: un producto tiene muchos movimientos (1:N por `codigoProducto`), y un usuario registra muchos movimientos (1:N por `usuario`).

### 4.3 DAO y consultas

| Método de `InventarioDao` | Consulta | Uso |
|---|---|---|
| `observarProductos()` | `SELECT * FROM productos ORDER BY codigo` (Flow) | Catálogo reactivo |
| `observarHistorial(codigo)` | `... movimientos WHERE codigoProducto = :codigo ORDER BY fecha DESC, id DESC` | Historial del detalle (RF-04) |
| `observarMovimientos()`, `observarUsuarios()` | Listas completas (Flow) | Nombres en el historial |
| `buscarProducto`, `buscarPorCodigoBarras` | Búsqueda por clave o por código de barras | Unicidad (RN-03) y escáner |
| `obtenerCategorias()` | `SELECT DISTINCT categoria` | Reutilizar categorías existentes |
| `insertarProducto`, `insertarMovimiento`, `guardarUsuarios` (`@Upsert`) | Inserciones | Altas |
| `actualizarDatosProducto(...)` | `UPDATE` solo de los campos descriptivos | Editar sin tocar el stock (RN-05) |
| `actualizarStock(codigo, esperado, nuevo)` | `UPDATE ... WHERE codigo = :codigo AND stockActual = :esperado AND :nuevo >= 0` | Concurrencia optimista y stock nunca negativo (RN-01) |

### 4.4 Transacciones y reglas de stock

- `crearProductoConEntrada` (`@Transaction`) inserta el producto y, si tiene stock inicial, su `ENTRADA` con el motivo "Stock inicial".
- `guardarMovimiento` (`@Transaction`) actualiza el stock solo si sigue siendo el que vio el usuario, y después inserta el movimiento. Si otra operación cambió el stock entretanto, no se guarda nada y la app avisa "El stock cambió. Revisa la cantidad e intenta nuevamente.".
- Cálculo del stock nuevo: `ENTRADA` suma, las dos salidas restan, y `AJUSTE` deja como stock la cantidad contada.
- Los movimientos solo se insertan. Un error se corrige con un ajuste nuevo, así que el historial completo se conserva (RN-05).
- Datos iniciales (`DatosDePrueba.kt`): 3 usuarios locales, 10 productos (P001 a P010) en 2 categorías (Poleras y Polerones), todos con stock mínimo 5. Tres de ellos parten en alerta.

### 4.5 Evidencia de persistencia SQLite

Evidencia tomada el 15-12-2026 en un teléfono físico (Xiaomi, modelo 220333QL) con la build de depuración. Se copió `databases/kaiju.db` con `adb exec-out run-as cl.kaiju.kaijuapp cat ...` y se consultó con SQLite:

```
tablas: productos, movimientos, usuarios, room_master_table, ...
productos: 10    movimientos: 2

id | producto | tipo    | cantidad | motivo        | registrado por    | stock actual
1  | P001     | AJUSTE  | 4        | Conteo fisico | Esteban Hernandez | 4
2  | P002     | ENTRADA | 67       | (sin motivo)  | José González     | 82
```

Después se cerró la aplicación a la fuerza (`am force-stop`) y se volvió a abrir. El detalle de P002 seguía mostrando 82 unidades y la entrada de +67 en su historial (Figura 22).

![Figura 15: Detalle con historial del más reciente al más antiguo](capturas/fig15-detalle-historial.png){w=220} ![Figura 22: Datos conservados tras cerrar y volver a abrir la app](capturas/fig22-persistencia-tras-reinicio.png){w=220}

\pagebreak

## 5. Backend y API externa

### 5.1 Backend de usuarios (compartido con DSY1104)

- **Repositorio:** https://github.com/pepestack/Sonido-Vivo-Backend
- **Tecnología:** Node.js, Express 5 y PostgreSQL. Usa una arquitectura en capas: rutas → controladores → servicios → repositorios, más middlewares de JWT y rol.
- **Despliegue:** el mismo código corre localmente (`server.js`, puerto 3000) o en AWS Lambda (`lambda.js` con `serverless-http`), con la base de datos en Amazon RDS.
- **Entidades de KaijuApp en PostgreSQL:** `kaiju_roles (id, nombre único)` y `kaiju_usuarios (id, nombre, correo único, contrasena_hash, rol_id → kaiju_roles, activo, creado_en)`. Son tablas separadas de las de Sonido Vivo, con sus propios tokens (los tokens de una app no sirven en la otra).
- **Controlador y servicio:** `kaiju.controller.js` y `kaiju.service.js` validan los datos (`400`), detectan correos duplicados (`409`), impiden que el Administrador cambie su propio rol o desactive su propia cuenta (`409`) y responden `404` si el usuario no existe. Las contraseñas se guardan con bcrypt (costo 10).

| Método | Ruta (`/api/v1/kaiju`) | Acceso | Uso en la app |
|---|---|---|---|
| `POST` | `/auth/login` | Público | Inicio de sesión (RF-01). Devuelve `accessToken` y `usuario` con su rol |
| `GET` | `/usuarios` | Administrador | Lista de usuarios |
| `POST` | `/usuarios` | Administrador | Crear usuario |
| `PUT` | `/usuarios/{id}` | Administrador | Editar; sin contraseña, conserva la actual |
| `DELETE` | `/usuarios/{id}` | Administrador | Eliminación lógica (`activo = false`), responde `204` |

**Consumo con Retrofit:** `data/remote/UsuarioApi.kt` declara los endpoints, y `UsuarioApiClient` crea la instancia con la URL base `BuildConfig.KAIJU_API_URL` (tomada de `kaiju.api.url` en `local.properties`; por defecto `http://10.0.2.2:3000/`), Gson y un tiempo máximo de 20 s. El token se envía en cada llamada con el encabezado `Authorization: Bearer <token>`. La versión entregada apunta al backend desplegado en AWS Lambda.

### 5.2 Manejo de errores y excepciones

| Situación | Dónde se captura | Mensaje en la interfaz |
|---|---|---|
| `HttpException` 401 en el login | `UsuarioRepository.llamar` → `ErrorBackend` → `SesionViewModel` | "Correo o contraseña incorrectos" |
| 401 en la gestión de usuarios | `UsuariosViewModel.mensajeDe` | "Tu sesión expiró. Cierra sesión y vuelve a ingresar." |
| 403 | `UsuariosViewModel.mensajeDe` | "Solo el Administrador puede gestionar usuarios." |
| 400 / 409 con detalle por campo | `ErrorBackend.detalles` | Error bajo el campo correspondiente |
| 429 | `SesionViewModel`, `MonsterViewModel` | "Demasiados intentos. Espera un momento e intenta nuevamente." |
| `IOException` (sin red o servidor caído) | ViewModels | "No se pudo conectar con el servidor. Revisa tu conexión e intenta nuevamente." |
| `JsonParseException` | `UsuarioRepository.errorDe`, ViewModels | "El servidor respondió en un formato inesperado." |
| Fallo al guardar en Room | `InventarioViewModel.ejecutarGuardado` | "No se pudo guardar. Revisa los datos e intenta nuevamente." (el formulario conserva lo escrito) |

`CancellationException` siempre se relanza, para no ocultar la cancelación de las corrutinas.

### 5.3 API externa (easter egg de Ragnarok Online)

- **Backend propio:** Spring Boot en AWS EC2 (https://github.com/Sebastiana-pablaza/Easter-egg-KaijuApp), expuesto por HTTPS con Caddy y DuckDNS en `https://apisnecoarc.duckdns.org/`. Consulta Divine Pride y guarda la API key en el servidor.
- **Endpoint:** `GET api/monster/random` devuelve `MonsterDto(id, nombre, nivel, raza, elemento, vida, spriteUrl)`.
- **En la app:** `MonsterApi` → `MonsterRepository`, que valida la respuesta (id > 0, nombre, sprite `https://`) → `MonsterViewModel` (estados de carga, éxito y error) → `TarjetaMonstruo`. Las imágenes se cargan con Coil.
- **Activación:** se activa al registrar correctamente una ENTRADA de 67 unidades. Si la consulta falla, el movimiento guardado no se revierte, y "Reintentar" vuelve a consultar sin tocar el stock.
- **Separación:** este servicio es independiente del backend de usuarios. No lee ni modifica productos, movimientos ni usuarios, y sus datos no se guardan.

![Figura 19: Datos de la API externa mostrados en la app](capturas/fig19-api-externa-monstruo.png){w=230}

\pagebreak

## 6. Interfaz, navegación y recursos nativos

### 6.1 Mapa de navegación por rol

La app abre en `inicio`, que redirige a `login`. Después de autenticarse, la persona llega al Catálogo.

| Ruta | Pantalla | Administrador | Encargado | Vendedor |
|---|---|:---:|:---:|:---:|
| `catalogo` (pestaña) | `PantallaCatalogo` | Sí | Sí | Sí |
| `detalle/{codigo}` | `PantallaDetalleProducto` | Sí (con Editar) | Sí | Sí |
| `formulario?codigo=` | `PantallaFormularioProducto` (crear o editar) | Sí | No | No |
| `movimiento` (pestaña) | `PantallaMovimiento` | 4 tipos | 4 tipos | Solo venta |
| `alertas` (pestaña con contador) | `PantallaAlertas` | Sí | Sí | No |
| `usuarios` (pestaña) | `PantallaUsuarios` | Sí | No | No |
| `formulario-usuario` | `PantallaFormularioUsuario` | Sí | No | No |

Las pestañas conservan su estado al cambiar entre ellas. Cerrar sesión limpia el historial de navegación de todas las pestañas.

![Figura 3: Menú del Vendedor (Catálogo y Movimiento)](capturas/fig03-catalogo-vendedor.png){w=200} ![Figura 6: Menú del Encargado (agrega Alertas)](capturas/fig06-catalogo-encargado.png){w=200} ![Figura 12: Menú del Administrador (agrega Usuarios y Nuevo producto)](capturas/fig12-catalogo-admin.png){w=200}

![Figura 13: Filtro por categoría](capturas/fig13-filtro-categoria.png){w=200} ![Figura 14: Búsqueda por nombre](capturas/fig14-busqueda.png){w=200} ![Figura 7: Alertas de stock bajo](capturas/fig07-alertas.png){w=200}

### 6.2 Formularios y validaciones

| Formulario | Validaciones |
|---|---|
| Producto | Código obligatorio y único (RN-03); al editar, el código y el stock no se pueden cambiar (RN-05). Nombre de al menos 3 caracteres. Categoría obligatoria, reutilizando una existente sin importar mayúsculas. Precio entero mayor que cero (RN-02). Stock actual y mínimo enteros ≥ 0. Código de barras opcional, EAN-13 o UPC-A válido y único |
| Movimiento | Producto existente; tipo permitido para el rol; cantidad entera mayor que cero (en un ajuste se permite 0); una salida no puede superar el stock (RN-01); una entrada no puede desbordar el máximo; el ajuste exige motivo (RN-04) |
| Usuario | Nombre obligatorio (máximo 100 caracteres); correo con formato válido (máximo 100); contraseña de 4 a 10 caracteres (opcional al editar); rol obligatorio |
| Login | Correo obligatorio y válido; contraseña obligatoria |

Cada error aparece bajo su campo, con un ícono y el borde en rojo, y se borra en cuanto el usuario corrige ese campo. Mientras se guarda, el botón se bloquea para evitar dobles envíos.

![Figura 16: Formulario de producto con errores](capturas/fig16-formulario-producto-errores.png){w=200} ![Figura 21: Edición con el código y el stock bloqueados](capturas/fig21-editar-producto.png){w=200} ![Figura 18: Formulario de usuario con errores](capturas/fig18-formulario-usuario-errores.png){w=200}

![Figura 4: Movimiento del Vendedor (solo venta)](capturas/fig04-movimiento-vendedor.png){w=200} ![Figura 5: RN-01, salida mayor al stock](capturas/fig05-salida-supera-stock.png){w=200} ![Figura 9: RN-04, ajuste sin motivo](capturas/fig09-ajuste-sin-motivo.png){w=200}

![Figura 10: Movimiento registrado (confirmación animada y contador de alertas)](capturas/fig10-movimiento-registrado.png){w=200} ![Figura 17: Gestión de usuarios (Administrador)](capturas/fig17-usuarios.png){w=200}

### 6.3 Animaciones y usabilidad

Al registrar un movimiento, `ResultadoMovimientoAnimado` muestra una confirmación animada, y aparece un snackbar "Movimiento registrado" (Figura 10). El ícono de Alertas muestra un contador con la cantidad de productos en stock bajo. Si no hay resultados, `EstadoVacio` lo explica en pantalla. La app usa tema oscuro con colores de alto contraste.

### 6.4 Recursos nativos

| Recurso | Uso en el caso | Permiso y flujo | Si se rechaza o falla |
|---|---|---|---|
| **Notificaciones** (`NotificadorStock`, canal `alertas_stock`) | Avisa al Administrador y al Encargado cuando un producto pasa a stock bajo (complementa RF-09) | `POST_NOTIFICATIONS` en Android 13 o superior. Se solicita desde la pestaña Alertas con "Activar avisos": si Android lo indica, primero muestra una explicación, y si ya se rechazó de forma permanente, abre los ajustes de la app. Antes de notificar, la app revisa el permiso y si las notificaciones están activadas | No se notifica y la app sigue funcionando: las alertas siguen visibles en la pestaña. Se informa con un snackbar |
| **Cámara mediante Google Code Scanner** (`EscanerCodigoBarras`) | Lee códigos EAN-13 y UPC-A para llenar el código de barras del producto o elegir un producto al registrar un movimiento | La app **no pide el permiso CAMERA**: Google Play services muestra la cámara y entrega solo el código leído. Si falta el módulo, lo instala la primera vez | Si se cancela, nada cambia. Si falla, aparece "No se pudo abrir el escáner" y siempre se puede elegir o escribir el producto a mano |

**Seguridad:** la notificación abre la app con un `PendingIntent` inmutable. El escáner nunca da a la app acceso directo a la cámara ni a las imágenes.

![Figura 8: Solicitud del permiso de notificaciones](capturas/fig08-permiso-notificaciones.png){w=200} ![Figura 20: Escáner de códigos de barras (Google Code Scanner)](capturas/fig20-escaner.png){w=200}

![Figura 11: Notificación de stock bajo recibida en el teléfono](capturas/fig11-notificacion-stock-bajo.png){w=380}

\pagebreak

## 7. Ejecución e instalación

### 7.1 Requisitos

- Android Studio con JDK 17 o superior (se usa el JBR incluido), Android SDK 37
- Dispositivo o emulador con Android 7.0 (API 24) o superior. Para el escáner se necesita Google Play services
- Backend de usuarios: Node.js 24+, npm 11+ y PostgreSQL 14+ (o Docker), o bien la instancia desplegada en AWS Lambda

### 7.2 Backend de usuarios

```
git clone https://github.com/pepestack/Sonido-Vivo-Backend.git
cd Sonido-Vivo-Backend && npm install
cp .env.example .env      # conexión a la base y JWT_SECRET (sin subirlo al repositorio)
docker compose up -d      # PostgreSQL local con el esquema
npm run db:seed           # cuentas de prueba, incluidas las de KaijuApp
npm run dev               # http://localhost:3000
```

Para el despliegue en la nube: `npm run lambda:subir:linux` (o `npm run lambda:subir` en Windows), con la base de datos en Amazon RDS.

### 7.3 Aplicación

1. Clonar https://github.com/pepestack/KaijuApp y abrirlo en Android Studio. Esperar a que Gradle sincronice.
2. Configurar la URL del backend en `local.properties` (este archivo no se sube al repositorio):
    - Backend desplegado: `kaiju.api.url=https://<url-id>.lambda-url.<region>.on.aws/`
    - Backend local en un teléfono físico: ejecutar `adb reverse tcp:3000 tcp:3000` y usar `kaiju.api.url=http://localhost:3000/` (la app bloquea HTTP sin cifrar hacia otras direcciones)
    - Emulador con el backend local: no hace falta configurar nada (por defecto usa `http://10.0.2.2:3000/`)
3. Ejecutar el módulo `app` e iniciar sesión con una cuenta de demostración.

La URL queda fija en la app al compilarla. Si se cambia, hay que volver a compilar e instalar.

### 7.4 Generación y firma del APK

1. Llave académica de práctica: `llaves/kaijuapp.jks`, alias `kaiju`. Se incluye en el repositorio porque el encargo lo pide; en un proyecto real no se publicaría.
2. Copiar `keystore.properties.example` como `keystore.properties` y reemplazar los dos `CHANGE_ME` por la contraseña. Este archivo está en `.gitignore`.
3. `app/build.gradle.kts` lee `keystore.properties` y aplica la configuración de firma al build `release`.
4. Compilar con `gradle assembleRelease` (APK) o `gradle bundleRelease` (AAB para Google Play). Los archivos quedan en `app/build/outputs/apk/release/app-release.apk` y `app/build/outputs/bundle/release/app-release.aab`. Si aparece `app-release-unsigned.apk`, Gradle no encontró `keystore.properties`.
5. Instalar con `adb install app-release.apk` o copiando el APK al teléfono. El APK firmado está publicado en el release de GitHub (`KaijuApp-v1.0.apk`).

\pagebreak

## 8. Testing

El detalle está en el informe aparte **DSY1105_002D_Equipo03_Informe_Testing.pdf**. En resumen:

- **Herramientas:** Kotest 6.2.7 (FunSpec sobre JUnit Platform), MockK 1.14.12 y kotlinx-coroutines-test 1.9.0. La cobertura se mide con JaCoCo, integrado en el plugin de Android (`enableUnitTestCoverage = true`).
- **Resultado:** 44 pruebas unitarias en 7 clases, con 44 aprobadas, 0 fallidas y 0 omitidas.
- **Cobertura de líneas del código lógico** (paquetes `model`, `viewmodel`, `repository` y `data/model`): **583 de 656 líneas, 88,9 %**. Esto supera el mínimo de 80 %. Si además se cuentan `data/remote` y `notificaciones`, la cobertura es de 85,1 % (583 de 685).
- **Alcance:** se excluyen de la medición la interfaz Compose, la navegación, el tema, el código que genera Room (`*_Impl`), `MainActivity`, `KaijuApplication` y los datos de prueba iniciales, porque no son lógica de la aplicación. Ninguna clase de lógica se excluye.
- **Reglas verificadas:** RN-01 a RN-06 y RF-01, RF-02, RF-03, RF-04, RF-05, RF-06, RF-07 y RF-09, además del CRUD de usuarios y la validación de códigos de barras (la tabla de trazabilidad está en la sección 1.3).
- **Pruebas instrumentadas:** `TarjetaProductoTest` y `TarjetaMonstruoTest` se ejecutan en un dispositivo.

\pagebreak

## 9. Trabajo colaborativo

| Recurso | Enlace |
|---|---|
| Repositorio de la app | https://github.com/pepestack/KaijuApp |
| Backend de usuarios | https://github.com/pepestack/Sonido-Vivo-Backend |
| Backend de la API externa | https://github.com/Sebastiana-pablaza/Easter-egg-KaijuApp |
| Planificación (Trello) | https://trello.com/b/o9dSc8Fp/kaijuapp |
| Carpeta de Drive del equipo | https://drive.google.com/drive/folders/1WHd4rQCI52z48mTNynwqBaFVcs_YqF-e |

### 9.1 Aportes por integrante

| Integrante | Commits en KaijuApp | Aportes principales |
|---|---|---|
| José Valentín Calderón González | 46 | Login y CRUD de usuarios con Retrofit contra el backend, y la API de KaijuApp en el backend. Animación de resultado y aviso de stock bajo. Configuración de la firma del APK y AAB. Refuerzo de las pruebas con Kotest/MockK. README |
| Sebastian Andres Apablaza Perez | 24 | Persistencia local con Room/SQLite, ViewModel de inventario y sus primeras pruebas, cierre de sesión y cambio de perfil, splash screen e ícono. Integración de la API externa (easter egg con backend Spring Boot en AWS) y prueba instrumentada de `TarjetaMonstruo` |
| Sebastian Moises Navarro Gonzales | 32 | Navegación por rol (`AppNavHost`, rutas), conexión de formularios al ViewModel, permiso, canal y notificador de stock bajo. Pruebas unitarias de InventarioViewModel, UsuariosViewModel e InventarioRepository, activación del reporte de cobertura (lógica sobre 80 %) y prueba instrumentada de `TarjetaProducto` |

Los conteos salen de `git shortlog -sn --all` del 15-12-2026. Los commits de Sebastian Navarro aparecen con dos nombres de autor (`sebi-nm` y `Sebastian Navarro`).

### 9.2 Versión final

Versión 1.0 de la aplicación (`versionCode 1`). El commit final de cada repositorio se indica en el documento de entrega del buzón AVA.

\pagebreak

## Anexo: índice de figuras

| N.º | Título | Sección |
|---|---|---|
| 0 | Diagrama de componentes | 3.1 |
| 1 | Pantalla de inicio de sesión | 2.3 |
| 2 | Credenciales inválidas rechazadas | 2.3 |
| 3 | Menú del Vendedor | 6.1 |
| 4 | Movimiento del Vendedor (solo venta) | 6.2 |
| 5 | RN-01: salida mayor al stock | 6.2 |
| 6 | Menú del Encargado | 6.1 |
| 7 | Alertas de stock bajo | 6.1 |
| 8 | Solicitud del permiso de notificaciones | 6.4 |
| 9 | RN-04: ajuste sin motivo | 6.2 |
| 10 | Movimiento registrado | 6.2 |
| 11 | Notificación de stock bajo | 6.4 |
| 12 | Menú del Administrador | 6.1 |
| 13 | Filtro por categoría | 6.1 |
| 14 | Búsqueda por nombre | 6.1 |
| 15 | Detalle con historial | 4.5 |
| 16 | Formulario de producto con errores | 6.2 |
| 17 | Gestión de usuarios | 6.2 |
| 18 | Formulario de usuario con errores | 6.2 |
| 19 | API externa en la app | 5.3 |
| 20 | Escáner de códigos de barras | 6.4 |
| 21 | Edición de producto | 6.2 |
| 22 | Persistencia tras reiniciar la app | 4.5 |

Todas las capturas son del 15-12-2026, tomadas en un teléfono físico con la versión 1.0 conectada al backend desplegado. Solo contienen datos ficticios.
