package cl.kaiju.kaijuapp.repository

import cl.kaiju.kaijuapp.data.model.LoginRequest
import cl.kaiju.kaijuapp.data.model.LoginResponse
import cl.kaiju.kaijuapp.data.model.UsuarioDto
import cl.kaiju.kaijuapp.data.model.UsuarioRequest
import cl.kaiju.kaijuapp.data.remote.UsuarioApi
import cl.kaiju.kaijuapp.database.InventarioDao
import cl.kaiju.kaijuapp.model.CuentaUsuario
import cl.kaiju.kaijuapp.model.Rol
import cl.kaiju.kaijuapp.model.Usuario
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.mockk.Runs
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.just
import io.mockk.mockk
import okhttp3.ResponseBody.Companion.toResponseBody
import retrofit2.HttpException
import retrofit2.Response

class UsuarioRepositorySpec : FunSpec({

    val anaDto = UsuarioDto(1, "Ana", "ana@kaiju.cl", "Administrador")
    val betoDto = UsuarioDto(2, "Beto", "beto@kaiju.cl", "Vendedor")
    val beto = CuentaUsuario(2, "Beto", "beto@kaiju.cl", Rol.VENDEDOR)
    val token = "Bearer abc"

    // Retrofit y Room falsos: no hay red ni base de datos.
    val api = mockk<UsuarioApi>()
    val dao = mockk<InventarioDao>()
    lateinit var repo: UsuarioRepository

    fun errorHttp(status: Int, cuerpo: String) =
        HttpException(Response.error<Any>(status, cuerpo.toResponseBody()))

    beforeTest {
        clearMocks(api, dao)
        coEvery { dao.guardarUsuarios(any()) } just Runs
        coEvery { api.iniciarSesion(any()) } returns LoginResponse("abc", anaDto)
        repo = UsuarioRepository(api, dao)
    }

    test("iniciar sesión guarda el token para las siguientes llamadas y copia al usuario en Room") {
        coEvery { api.listar(token) } returns listOf(anaDto, betoDto)

        repo.iniciarSesion("ana@kaiju.cl", "1234") shouldBe Usuario(1, "Ana", Rol.ADMINISTRADOR)
        coVerify(exactly = 1) { api.iniciarSesion(LoginRequest("ana@kaiju.cl", "1234")) }
        coVerify(exactly = 1) { dao.guardarUsuarios(listOf(Usuario(1, "Ana", Rol.ADMINISTRADOR))) }

        repo.listar() shouldBe listOf(CuentaUsuario(1, "Ana", "ana@kaiju.cl", Rol.ADMINISTRADOR), beto)
        coVerify(exactly = 1) {
            dao.guardarUsuarios(listOf(Usuario(1, "Ana", Rol.ADMINISTRADOR), Usuario(2, "Beto", Rol.VENDEDOR)))
        }
    }

    test("sin sesión o después de cerrarla no se llama al backend") {
        shouldThrow<ErrorBackend> { repo.listar() }.status shouldBe 401

        repo.iniciarSesion("ana@kaiju.cl", "1234")
        repo.cerrarSesion()
        shouldThrow<ErrorBackend> { repo.listar() }.status shouldBe 401

        coVerify(exactly = 0) { api.listar(any()) }
    }

    test("crear y actualizar envían el rol con el texto del backend y copian el resultado en Room") {
        coEvery { api.crear(any(), any()) } returns betoDto
        coEvery { api.actualizar(any(), any(), any()) } returns betoDto
        repo.iniciarSesion("ana@kaiju.cl", "1234")

        repo.crear("Beto", "beto@kaiju.cl", "1234", Rol.VENDEDOR) shouldBe beto
        coVerify(exactly = 1) {
            api.crear(token, UsuarioRequest("Beto", "beto@kaiju.cl", "1234", "Vendedor"))
        }

        // Contraseña null: el backend deja la actual.
        repo.actualizar(2, "Beto", "beto@kaiju.cl", null, Rol.ENCARGADO_INVENTARIO) shouldBe beto
        coVerify(exactly = 1) {
            api.actualizar(token, 2, UsuarioRequest("Beto", "beto@kaiju.cl", null, "Encargado de inventario"))
        }
        coVerify(exactly = 2) { dao.guardarUsuarios(listOf(Usuario(2, "Beto", Rol.VENDEDOR))) }
    }

    test("un error HTTP se traduce a ErrorBackend con el mensaje de cada campo") {
        coEvery { api.iniciarSesion(any()) } throws errorHttp(
            400, """{"error":"Datos inválidos","detalles":{"correo":"Formato incorrecto"}}"""
        )

        val error = shouldThrow<ErrorBackend> { repo.iniciarSesion("ana", "1234") }

        error.status shouldBe 400
        error.message shouldBe "Datos inválidos"
        error.detalles shouldBe mapOf("correo" to "Formato incorrecto")
    }

    test("si el error no trae el JSON esperado se usa un mensaje genérico") {
        listOf("<html>Bad Gateway</html>", "").forEach { cuerpo ->
            coEvery { api.iniciarSesion(any()) } throws errorHttp(502, cuerpo)

            val error = shouldThrow<ErrorBackend> { repo.iniciarSesion("ana@kaiju.cl", "1234") }

            error.message shouldBe "El servidor respondió con un error (HTTP 502)"
            error.detalles shouldBe emptyMap<String, String>()
        }
    }

    test("eliminar acepta el 204 y convierte un rechazo en ErrorBackend") {
        repo.iniciarSesion("ana@kaiju.cl", "1234")
        coEvery { api.eliminar(token, 2) } returns Response.success(204, Unit)
        coEvery { api.eliminar(token, 1) } returns
            Response.error<Unit>(409, """{"error":"No puedes eliminar tu propia cuenta"}""".toResponseBody())

        repo.eliminar(2)
        coVerify(exactly = 1) { api.eliminar(token, 2) }

        val error = shouldThrow<ErrorBackend> { repo.eliminar(1) }
        error.status shouldBe 409
        error.message shouldBe "No puedes eliminar tu propia cuenta"
    }

    test("un rol desconocido se rechaza y no queda sesión ni copia en Room") {
        coEvery { api.iniciarSesion(any()) } returns LoginResponse("abc", anaDto.copy(rol = "Gerente"))

        shouldThrow<ErrorBackend> { repo.iniciarSesion("ana@kaiju.cl", "1234") }
            .message shouldBe "El servidor respondió un rol desconocido"

        coVerify(exactly = 0) { dao.guardarUsuarios(any()) }
        shouldThrow<ErrorBackend> { repo.listar() }.status shouldBe 401
    }
})
