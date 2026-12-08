package cl.kaiju.kaijuapp.repository

import cl.kaiju.kaijuapp.database.InventarioDao
import cl.kaiju.kaijuapp.model.Movimiento
import cl.kaiju.kaijuapp.model.Producto
import cl.kaiju.kaijuapp.model.Rol
import cl.kaiju.kaijuapp.model.TipoMovimiento
import cl.kaiju.kaijuapp.model.Usuario
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.mockk.Runs
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf

class InventarioRepositorySpec : FunSpec({

    val polera = Producto(
        codigo = "POL-001", nombre = "Polera básica", descripcion = "Algodón",
        categoria = "Poleras", tipo = "Prenda", precio = 9990, stockActual = 5, stockMinimo = 3,
        codigoBarras = "4006381333931"
    )
    val admin = Usuario(1, "Ana", Rol.ADMINISTRADOR)
    val entrada = Movimiento(
        id = 7, codigoProducto = "POL-001", tipo = TipoMovimiento.ENTRADA, cantidad = 5, usuario = 1
    )

    fun daoFalso(): InventarioDao {
        val dao = mockk<InventarioDao>()
        every { dao.observarProductos() } returns flowOf(listOf(polera))
        every { dao.observarMovimientos() } returns flowOf(listOf(entrada))
        every { dao.observarUsuarios() } returns flowOf(listOf(admin))
        return dao
    }

    test("un producto nuevo con stock crea también su entrada inicial; con stock 0 no") {
        val dao = daoFalso()
        coEvery { dao.crearProductoConEntrada(any(), any()) } just Runs
        val repo = InventarioRepository(dao)

        repo.agregarProducto(polera, usuarioId = 1)
        coVerify(exactly = 1) {
            dao.crearProductoConEntrada(polera, match<Movimiento> {
                it.codigoProducto == "POL-001" && it.tipo == TipoMovimiento.ENTRADA &&
                    it.cantidad == 5 && it.motivo == "Stock inicial" && it.usuario == 1
            })
        }

        val sinStock = polera.copy(codigo = "POL-002", stockActual = 0)
        repo.agregarProducto(sinStock, usuarioId = 1)
        coVerify(exactly = 1) { dao.crearProductoConEntrada(sinStock, null) }
    }

    test("actualizar informa si el producto todavía existía") {
        val dao = daoFalso()
        // El DAO devuelve cuántas filas cambió: 1 la primera vez y 0 cuando ya no existe.
        coEvery {
            dao.actualizarDatosProducto(
                "POL-001", "Polera básica", "Algodón", "Poleras", "Prenda", 9990, 3, null, "4006381333931"
            )
        } returnsMany listOf(1, 0)
        val repo = InventarioRepository(dao)

        repo.actualizarProducto(polera) shouldBe true
        repo.actualizarProducto(polera) shouldBe false
    }

    test("registrar un movimiento pasa el stock esperado al DAO y devuelve su respuesta") {
        val dao = daoFalso()
        coEvery { dao.guardarMovimiento(any(), any(), any()) } returnsMany listOf(true, false)
        val repo = InventarioRepository(dao)
        suspend fun vender() = repo.registrarMovimiento(
            "POL-001", TipoMovimiento.SALIDA_VENTA, 2, null, usuarioId = 1, stockEsperado = 5, nuevoStock = 3
        )

        vender() shouldBe true
        vender() shouldBe false // el stock cambió entremedio

        coVerify(exactly = 2) {
            dao.guardarMovimiento(match {
                it.codigoProducto == "POL-001" && it.tipo == TipoMovimiento.SALIDA_VENTA &&
                    it.cantidad == 2 && it.motivo == null && it.usuario == 1
            }, 5, 3)
        }
    }

    test("las consultas entregan lo que hay en Room") {
        val dao = daoFalso()
        coEvery { dao.buscarProducto("POL-001") } returns polera
        coEvery { dao.buscarPorCodigoBarras("4006381333931") } returns polera
        coEvery { dao.obtenerCategorias() } returns listOf("Poleras")
        coEvery { dao.buscarUsuario(1) } returns admin
        every { dao.observarHistorial("POL-001") } returns flowOf(listOf(entrada))
        val repo = InventarioRepository(dao)

        repo.productos.first() shouldBe listOf(polera)
        repo.movimientos.first() shouldBe listOf(entrada)
        repo.usuarios.first() shouldBe listOf(admin)
        repo.buscarProducto("POL-001") shouldBe polera
        repo.buscarPorCodigoBarras("4006381333931") shouldBe polera
        repo.obtenerCategorias() shouldBe listOf("Poleras")
        repo.buscarUsuario(1) shouldBe admin
        repo.historialDe("POL-001").first() shouldBe listOf(entrada)
    }
})
