package cl.kaiju.kaijuapp.viewmodel

import cl.kaiju.kaijuapp.model.Rol
import cl.kaiju.kaijuapp.model.SesionEstado
import cl.kaiju.kaijuapp.model.Usuario
import cl.kaiju.kaijuapp.repository.ErrorBackend
import cl.kaiju.kaijuapp.repository.UsuarioRepository
import com.google.gson.JsonParseException
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import io.mockk.Runs
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
class SesionViewModelSpec : FunSpec({

    val dispatcher = StandardTestDispatcher()
    beforeTest { Dispatchers.setMain(dispatcher) }
    afterTest { Dispatchers.resetMain() }

    val admin = Usuario(1, "Ana", Rol.ADMINISTRADOR)

    // Intenta ingresar con datos bien escritos y el backend respondiendo ese error.
    fun ingresarConError(error: Exception): SesionViewModel {
        val repo = mockk<UsuarioRepository>()
        coEvery { repo.iniciarSesion(any(), any()) } throws error
        val vm = SesionViewModel(repo)
        vm.actualizarCorreo("ana@kaiju.cl")
        vm.actualizarContrasena("1234")
        runTest(dispatcher) {
            vm.iniciarSesion()
            advanceUntilIdle()
        }
        vm.estado.value.cargando shouldBe false
        vm.estado.value.sesionIniciada shouldBe false
        return vm
    }

    test("RF-01: los datos mal escritos se marcan en su campo sin llamar al backend") {
        val repo = mockk<UsuarioRepository>()
        val vm = SesionViewModel(repo)

        runTest(dispatcher) {
            vm.iniciarSesion()
            advanceUntilIdle()
            vm.estado.value.errorCorreo shouldBe "Ingresa tu correo"
            vm.estado.value.errorContrasena shouldBe "Ingresa tu contraseña"

            vm.actualizarContrasena("1234")
            vm.estado.value.errorContrasena.shouldBeNull() // escribir borra el error del campo

            vm.actualizarCorreo("ana@kaiju") // falta el dominio
            vm.iniciarSesion()
            advanceUntilIdle()
            vm.estado.value.errorCorreo shouldBe "Ingresa un correo válido"
        }
        coVerify(exactly = 0) { repo.iniciarSesion(any(), any()) }
    }

    test("RF-01: un ingreso correcto activa al usuario y borra la contraseña del estado") {
        val repo = mockk<UsuarioRepository>()
        coEvery { repo.iniciarSesion(any(), any()) } returns admin
        val vm = SesionViewModel(repo)
        vm.estado.value.rolActivo.shouldBeNull()
        vm.actualizarCorreo("  ANA@Kaiju.cl ")
        vm.actualizarContrasena("1234")

        runTest(dispatcher) {
            vm.iniciarSesion()
            vm.estado.value.cargando shouldBe true
            vm.iniciarSesion() // doble toque: se ignora
            advanceUntilIdle()
        }

        coVerify(exactly = 1) { repo.iniciarSesion("ana@kaiju.cl", "1234") }
        vm.estado.value.cargando shouldBe false
        vm.estado.value.contrasena shouldBe ""
        vm.estado.value.sesionIniciada shouldBe true
        vm.estado.value.rolActivo shouldBe Rol.ADMINISTRADOR
    }

    test("un 401 no revela qué campo falló, aunque el backend lo diga") {
        val vm = ingresarConError(ErrorBackend(401, "No autorizado", mapOf("correo" to "El correo no existe")))

        vm.estado.value.errorCredenciales shouldBe "Correo o contraseña incorrectos"
        vm.estado.value.errorCorreo.shouldBeNull()
        vm.estado.value.errorContrasena.shouldBeNull()

        vm.actualizarCorreo("otra@kaiju.cl")
        vm.estado.value.errorCredenciales.shouldBeNull()
    }

    test("un 400 marca el campo; sin detalles se muestra el mensaje general") {
        val conDetalle = ingresarConError(
            ErrorBackend(400, "Datos inválidos", mapOf("contrasena" to "Debe tener entre 4 y 10 caracteres"))
        )
        conDetalle.estado.value.errorContrasena shouldBe "Debe tener entre 4 y 10 caracteres"
        conDetalle.estado.value.errorCorreo.shouldBeNull()
        conDetalle.estado.value.errorGeneral.shouldBeNull()

        val sinDetalle = ingresarConError(ErrorBackend(500, "Error interno"))
        sinDetalle.estado.value.errorGeneral shouldBe "Error interno"
    }

    test("los problemas que no son de un campo se muestran como error general") {
        listOf(
            ErrorBackend(429, "Too many requests") to
                "Demasiados intentos. Espera un momento e intenta nuevamente.",
            IOException() to
                "No se pudo conectar con el servidor. Revisa tu conexión e intenta nuevamente.",
            JsonParseException("json") to "El servidor respondió en un formato inesperado."
        ).forEach { (error, mensajeEsperado) ->
            ingresarConError(error).estado.value.errorGeneral shouldBe mensajeEsperado
        }
    }

    test("cerrar sesión borra el token del Repository y deja el login vacío") {
        val repo = mockk<UsuarioRepository>()
        coEvery { repo.iniciarSesion(any(), any()) } returns admin
        every { repo.cerrarSesion() } just Runs
        val vm = SesionViewModel(repo)
        vm.actualizarCorreo("ana@kaiju.cl")
        vm.actualizarContrasena("1234")
        runTest(dispatcher) {
            vm.iniciarSesion()
            advanceUntilIdle()
        }
        vm.estado.value.sesionIniciada shouldBe true

        vm.cerrarSesion()

        verify(exactly = 1) { repo.cerrarSesion() }
        vm.estado.value shouldBe SesionEstado()
    }
})
