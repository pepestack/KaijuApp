package cl.kaiju.kaijuapp.viewmodel

import cl.kaiju.kaijuapp.model.CuentaUsuario
import cl.kaiju.kaijuapp.model.EventoUsuarios
import cl.kaiju.kaijuapp.model.FormularioUsuarioErrores
import cl.kaiju.kaijuapp.model.FormularioUsuarioEstado
import cl.kaiju.kaijuapp.model.ListaUsuariosEstado
import cl.kaiju.kaijuapp.model.Rol
import cl.kaiju.kaijuapp.repository.ErrorBackend
import cl.kaiju.kaijuapp.repository.UsuarioRepository
import com.google.gson.JsonParseException
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import io.mockk.Runs
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.just
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
class UsuariosViewModelSpec : FunSpec({

    val dispatcher = StandardTestDispatcher()
    beforeTest { Dispatchers.setMain(dispatcher) }
    afterTest { Dispatchers.resetMain() }

    val ana = CuentaUsuario(1, "Ana", "ana@kaiju.cl", Rol.ADMINISTRADOR)
    val beto = CuentaUsuario(2, "Beto", "beto@kaiju.cl", Rol.VENDEDOR)
    val carla = CuentaUsuario(3, "Carla", "carla@kaiju.cl", Rol.ENCARGADO_INVENTARIO)
    val sinConexion = "No se pudo conectar con el servidor. Revisa tu conexión e intenta nuevamente."

    fun repositorioCon(vararg usuarios: CuentaUsuario): UsuarioRepository {
        val repo = mockk<UsuarioRepository>()
        coEvery { repo.listar() } returns usuarios.toList()
        return repo
    }

    test("la lista se pide una vez por sesión y solo se recarga a pedido") {
        val repo = repositorioCon(ana, beto)
        val vm = UsuariosViewModel(repo)

        runTest(dispatcher) {
            vm.cargarSiHaceFalta()
            vm.lista.value.cargando shouldBe true
            vm.cargar() // ya hay una carga en curso: se ignora
            advanceUntilIdle()
            vm.lista.value shouldBe ListaUsuariosEstado(usuarios = listOf(ana, beto))

            vm.cargarSiHaceFalta() // ya está cargada
            advanceUntilIdle()
            coVerify(exactly = 1) { repo.listar() }

            vm.cargar() // recarga pedida por el usuario
            advanceUntilIdle()
            coVerify(exactly = 2) { repo.listar() }
        }
    }

    test("si falla la recarga se conserva la lista y cada error tiene su mensaje") {
        val casos = listOf(
            ErrorBackend(401, "jwt expired") to "Tu sesión expiró. Cierra sesión y vuelve a ingresar.",
            ErrorBackend(403, "forbidden") to "Solo el Administrador puede gestionar usuarios.",
            ErrorBackend(500, "Error interno") to "Error interno",
            IOException() to sinConexion,
            JsonParseException("json") to "El servidor respondió en un formato inesperado.",
            IllegalStateException() to "Ocurrió un error inesperado. Intenta nuevamente."
        )

        casos.forEach { (error, mensajeEsperado) ->
            val repo = mockk<UsuarioRepository>()
            coEvery { repo.listar() } returns listOf(ana) andThenThrows error
            val vm = UsuariosViewModel(repo)

            runTest(dispatcher) {
                vm.cargar()
                advanceUntilIdle()
                vm.cargar()
                advanceUntilIdle()
            }

            vm.lista.value shouldBe ListaUsuariosEstado(
                usuarios = listOf(ana), cargando = false, error = mensajeEsperado
            )
        }
    }

    test("un formulario vacío marca todos los campos y escribir borra el error de ese campo") {
        val repo = repositorioCon()
        val vm = UsuariosViewModel(repo)

        runTest(dispatcher) {
            vm.guardar()
            advanceUntilIdle()
        }

        vm.formulario.value.errores shouldBe FormularioUsuarioErrores(
            nombre = "Ingresa el nombre", correo = "Ingresa el correo",
            contrasena = "Ingresa una contraseña", rol = "Selecciona un rol"
        )
        coVerify(exactly = 0) { repo.crear(any(), any(), any(), any()) }

        vm.actualizarNombre("Beto")
        vm.formulario.value.errores.nombre.shouldBeNull()
        vm.formulario.value.errores.correo shouldBe "Ingresa el correo" // los demás siguen marcados

        vm.actualizarCorreo("beto@kaiju.cl")
        vm.actualizarContrasena("1234")
        vm.actualizarRol(Rol.VENDEDOR)
        vm.formulario.value.errores.hayErrores shouldBe false
    }

    test("valida los límites de largo y el formato del correo") {
        val repo = repositorioCon()
        val vm = UsuariosViewModel(repo)

        // Nunca se elige rol, así el formulario no llega a guardarse y solo se miran los errores.
        fun erroresCon(nombre: String, correo: String, contrasena: String): FormularioUsuarioErrores {
            vm.actualizarNombre(nombre)
            vm.actualizarCorreo(correo)
            vm.actualizarContrasena(contrasena)
            vm.guardar()
            return vm.formulario.value.errores
        }

        // Justo dentro del límite se acepta.
        erroresCon("a".repeat(100), "a@b.cl", "1234") shouldBe
            FormularioUsuarioErrores(rol = "Selecciona un rol")
        erroresCon("Ana", "a@b.cl", "1234567890") shouldBe
            FormularioUsuarioErrores(rol = "Selecciona un rol")

        // Un carácter más o uno menos se rechaza.
        val largo = "Debe tener entre 4 y 10 caracteres"
        erroresCon("a".repeat(101), "sin-arroba.cl", "123") shouldBe FormularioUsuarioErrores(
            nombre = "Máximo 100 caracteres", correo = "Ingresa un correo válido",
            contrasena = largo, rol = "Selecciona un rol"
        )
        erroresCon("Ana", "a".repeat(100) + "@b.cl", "12345678901") shouldBe FormularioUsuarioErrores(
            correo = "Ingresa un correo válido", contrasena = largo, rol = "Selecciona un rol"
        )
    }

    test("crear envía los datos normalizados una sola vez y agrega el usuario en orden") {
        val repo = repositorioCon(ana, carla)
        coEvery { repo.crear(any(), any(), any(), any()) } returns beto
        val vm = UsuariosViewModel(repo)

        runTest(dispatcher) {
            vm.cargar()
            advanceUntilIdle()
            vm.prepararNuevo()
            vm.actualizarNombre("  Beto ")
            vm.actualizarCorreo(" BETO@Kaiju.cl ")
            vm.actualizarContrasena("1234")
            vm.actualizarRol(Rol.VENDEDOR)

            vm.guardar()
            vm.guardando.value shouldBe true
            vm.guardar() // doble toque en el botón: se ignora
            advanceUntilIdle()
        }

        coVerify(exactly = 1) { repo.crear("Beto", "beto@kaiju.cl", "1234", Rol.VENDEDOR) }
        coVerify(exactly = 1) { repo.listar() } // no se vuelve a pedir la lista
        vm.lista.value.usuarios shouldBe listOf(ana, beto, carla)
        vm.formulario.value shouldBe FormularioUsuarioEstado()
        vm.guardando.value shouldBe false
        vm.evento.value shouldBe EventoUsuarios.Guardado

        vm.consumirEvento()
        vm.evento.value.shouldBeNull()
    }

    test("editar sin contraseña no la cambia y reemplaza al usuario en la lista") {
        val repo = repositorioCon(ana, beto)
        val editado = beto.copy(nombre = "Beto Soto")
        coEvery { repo.actualizar(any(), any(), any(), any(), any()) } returns editado
        val vm = UsuariosViewModel(repo)

        runTest(dispatcher) {
            vm.cargar()
            advanceUntilIdle()

            vm.prepararEdicion(beto)
            vm.formulario.value.esEdicion shouldBe true
            vm.actualizarNombre("Beto Soto")
            vm.guardar()
            advanceUntilIdle()
            coVerify(exactly = 1) { repo.actualizar(2, "Beto Soto", "beto@kaiju.cl", null, Rol.VENDEDOR) }
            vm.lista.value.usuarios shouldBe listOf(ana, editado) // reemplazado, no duplicado

            // Si escribe una contraseña nueva, esa sí viaja.
            vm.prepararEdicion(editado)
            vm.actualizarContrasena("nueva1")
            vm.guardar()
            advanceUntilIdle()
            coVerify(exactly = 1) { repo.actualizar(2, "Beto Soto", "beto@kaiju.cl", "nueva1", Rol.VENDEDOR) }
        }
    }

    test("un rechazo del backend va al campo que falló; si no es de un campo, va al mensaje") {
        val repo = repositorioCon()
        val vm = UsuariosViewModel(repo)
        vm.prepararEdicion(beto)

        fun guardarConError(error: Exception) {
            coEvery { repo.actualizar(any(), any(), any(), any(), any()) } throws error
            runTest(dispatcher) {
                vm.guardar()
                advanceUntilIdle()
            }
        }

        guardarConError(ErrorBackend(409, "Conflicto", mapOf("correo" to "El correo ya está registrado")))
        vm.formulario.value.errores shouldBe FormularioUsuarioErrores(correo = "El correo ya está registrado")
        vm.mensaje.value.shouldBeNull()

        guardarConError(ErrorBackend(409, "No puedes cambiar tu propio rol"))
        vm.mensaje.value shouldBe "No puedes cambiar tu propio rol"
        vm.mensajeMostrado()
        vm.mensaje.value.shouldBeNull()

        guardarConError(IOException())
        vm.mensaje.value shouldBe sinConexion

        // Tras fallar, lo escrito sigue ahí y se puede reintentar.
        vm.formulario.value.nombre shouldBe "Beto"
        vm.guardando.value shouldBe false
        vm.evento.value.shouldBeNull()
    }

    test("eliminar quita al usuario de la lista solo si el backend lo acepta") {
        val repo = repositorioCon(ana, beto)
        coEvery { repo.eliminar(ana.id) } throws ErrorBackend(409, "No puedes eliminar tu propia cuenta")
        coEvery { repo.eliminar(beto.id) } just Runs
        val vm = UsuariosViewModel(repo)

        runTest(dispatcher) {
            vm.cargar()
            advanceUntilIdle()

            vm.eliminar(ana)
            advanceUntilIdle()
            vm.lista.value.usuarios shouldBe listOf(ana, beto)
            vm.mensaje.value shouldBe "No puedes eliminar tu propia cuenta"
            vm.evento.value.shouldBeNull()

            vm.eliminar(beto)
            vm.eliminar(beto) // doble toque: se ignora
            advanceUntilIdle()
        }

        coVerify(exactly = 1) { repo.eliminar(beto.id) }
        vm.lista.value.usuarios shouldBe listOf(ana)
        vm.evento.value shouldBe EventoUsuarios.Eliminado("Beto")
        vm.guardando.value shouldBe false
    }

    test("al cerrar sesión no queda nada para el siguiente perfil y la lista se vuelve a pedir") {
        val repo = repositorioCon(ana)
        val vm = UsuariosViewModel(repo)

        runTest(dispatcher) {
            vm.cargarSiHaceFalta()
            advanceUntilIdle()
            vm.prepararEdicion(ana)

            vm.limpiar()
            vm.lista.value shouldBe ListaUsuariosEstado()
            vm.formulario.value shouldBe FormularioUsuarioEstado()

            vm.cargarSiHaceFalta()
            advanceUntilIdle()
        }
        coVerify(exactly = 2) { repo.listar() }
    }
})
