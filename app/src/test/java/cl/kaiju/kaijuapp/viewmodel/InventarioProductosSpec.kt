package cl.kaiju.kaijuapp.viewmodel

import cl.kaiju.kaijuapp.model.EventoUi
import cl.kaiju.kaijuapp.model.FormularioMovimientoErrores
import cl.kaiju.kaijuapp.model.FormularioProductoEstado
import cl.kaiju.kaijuapp.model.Movimiento
import cl.kaiju.kaijuapp.model.Producto
import cl.kaiju.kaijuapp.model.Rol
import cl.kaiju.kaijuapp.model.TipoMovimiento
import cl.kaiju.kaijuapp.model.Usuario
import cl.kaiju.kaijuapp.repository.InventarioRepository
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import io.mockk.Runs
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain

// Lo que InventarioViewModelSpec no cubre: formulario de productos, catálogo, escáner y fallas al guardar.
@OptIn(ExperimentalCoroutinesApi::class)
class InventarioProductosSpec : FunSpec({

    val dispatcher = StandardTestDispatcher()
    beforeTest { Dispatchers.setMain(dispatcher) }
    afterTest { Dispatchers.resetMain() }

    val admin = Usuario(1, "Admin de prueba", Rol.ADMINISTRADOR)
    val encargado = Usuario(2, "Encargado de prueba", Rol.ENCARGADO_INVENTARIO)
    val ean = "4006381333931"
    val polera = Producto(
        codigo = "POL-001", nombre = "Polera básica", descripcion = "Algodón",
        categoria = "Poleras", tipo = "Prenda", precio = 9990, stockActual = 5, stockMinimo = 3,
        codigoBarras = ean
    )
    val buzo = Producto(
        codigo = "BUZ-001", nombre = "Buzo gris", descripcion = "", categoria = "Buzos",
        tipo = "Prenda", precio = 19990, stockActual = 1, stockMinimo = 2
    )

    fun repositorioFalso(): InventarioRepository {
        val repo = mockk<InventarioRepository>()
        every { repo.productos } returns flowOf(listOf(polera, buzo))
        every { repo.usuarios } returns flowOf(listOf(admin, encargado))
        coEvery { repo.buscarProducto(any()) } returns null
        coEvery { repo.buscarProducto("POL-001") } returns polera
        coEvery { repo.buscarPorCodigoBarras(any()) } returns null
        coEvery { repo.buscarPorCodigoBarras(ean) } returns polera
        coEvery { repo.obtenerCategorias() } returns listOf("Poleras", "Buzos")
        coEvery { repo.buscarUsuario(any()) } returns null
        coEvery { repo.buscarUsuario(1) } returns admin
        coEvery { repo.buscarUsuario(2) } returns encargado
        return repo
    }

    fun InventarioViewModel.escribirProductoValido() {
        prepararNuevoProducto()
        actualizarCodigo(" POL-002 ")
        actualizarNombre(" Polera estampada ")
        actualizarDescripcion("Algodón")
        actualizarCategoria("poleras") // ya existe como "Poleras"
        actualizarTipo("Prenda")
        actualizarPrecio("12990")
        actualizarStockActual("4")
        actualizarStockMinimo("2")
        actualizarDetalle("   ")
        actualizarCodigoBarras("036000291452") // UPC-A de 12 dígitos
    }

    test("un administrador crea un producto y se guarda con los datos normalizados") {
        val repo = repositorioFalso()
        coEvery { repo.agregarProducto(any(), any()) } just Runs
        val vm = InventarioViewModel(repo)
        vm.escribirProductoValido()

        runTest(dispatcher) {
            vm.guardarProducto(admin)
            advanceUntilIdle()
        }

        coVerify(exactly = 1) {
            repo.agregarProducto(
                Producto(
                    codigo = "POL-002", nombre = "Polera estampada", descripcion = "Algodón",
                    categoria = "Poleras", tipo = "Prenda", precio = 12990, stockActual = 4, stockMinimo = 2,
                    detalle = null, codigoBarras = "0036000291452"
                ),
                admin.id
            )
        }
        vm.evento.value shouldBe EventoUi.ProductoGuardado
        vm.estadoFormularioProducto.value shouldBe FormularioProductoEstado(stockActual = "0")
        vm.consumirEvento()
        vm.evento.value.shouldBeNull()
    }

    test("solo un administrador con sesión puede guardar productos") {
        val repo = repositorioFalso()
        val vm = InventarioViewModel(repo)

        listOf(encargado, null).forEach { usuario ->
            vm.escribirProductoValido()
            runTest(dispatcher) {
                vm.guardarProducto(usuario)
                advanceUntilIdle()
            }
            vm.errorOperacion.value shouldBe "Solo un administrador activo puede guardar productos"
            vm.errorMostrado()
            vm.errorOperacion.value.shouldBeNull()
        }
        coVerify(exactly = 0) { repo.agregarProducto(any(), any()) }
    }

    test("RN-05: editar no cambia el código ni pisa un stock que cambió durante la edición") {
        val repo = repositorioFalso()
        coEvery { repo.actualizarProducto(any()) } returns true
        val vm = InventarioViewModel(repo)

        runTest(dispatcher) {
            vm.prepararEdicionProducto("POL-001")
            advanceUntilIdle()
            vm.evento.value shouldBe EventoUi.EdicionLista("POL-001")
            vm.esEdicion.value shouldBe true

            vm.actualizarCodigo("OTRO")
            vm.actualizarStockActual("999")
            vm.estadoFormularioProducto.value.codigo shouldBe "POL-001"
            vm.estadoFormularioProducto.value.stockActual shouldBe "5"
            vm.actualizarPrecio("10990")

            // Mientras edita, otro movimiento deja el stock en 9.
            coEvery { repo.buscarProducto("POL-001") } returns polera.copy(stockActual = 9)
            vm.guardarProducto(admin)
            advanceUntilIdle()
        }

        coVerify(exactly = 1) { repo.actualizarProducto(polera.copy(precio = 10990, stockActual = 9)) }
        vm.evento.value shouldBe EventoUi.ProductoGuardado
        vm.esEdicion.value shouldBe false
    }

    test("si el producto ya no existe se avisa al abrir la edición y al guardarla") {
        val repo = repositorioFalso()
        coEvery { repo.actualizarProducto(any()) } returns false
        val vm = InventarioViewModel(repo)

        runTest(dispatcher) {
            vm.prepararEdicionProducto("NO-EXISTE")
            advanceUntilIdle()
            vm.errorOperacion.value shouldBe "El producto ya no existe"
            vm.esEdicion.value shouldBe false
            vm.errorMostrado()

            // Desaparece justo al escribir: el Repository no encuentra la fila.
            vm.prepararEdicionProducto("POL-001")
            advanceUntilIdle()
            vm.consumirEvento()
            vm.guardarProducto(admin)
            advanceUntilIdle()
            vm.errorOperacion.value shouldBe "El producto ya no existe"
            vm.errorMostrado()

            // Desaparece antes de guardar: ni siquiera se intenta escribir.
            coEvery { repo.buscarProducto("POL-001") } returns null
            vm.guardarProducto(admin)
            advanceUntilIdle()
            vm.errorOperacion.value shouldBe "El producto ya no existe"
        }
        coVerify(exactly = 1) { repo.actualizarProducto(any()) }
        vm.evento.value.shouldBeNull()
    }

    test("el formulario de producto rechaza campos vacíos, stock negativo y códigos de barras ajenos") {
        val repo = repositorioFalso()
        val vm = InventarioViewModel(repo)
        vm.prepararNuevoProducto()
        vm.actualizarStockActual("-1")
        vm.actualizarStockMinimo("dos")
        vm.actualizarCodigoBarras("123")

        vm.validarFormularioProducto() shouldBe false
        val errores = vm.estadoFormularioProducto.value.errores
        errores.codigo shouldBe "El código es obligatorio"
        errores.nombre shouldBe "El nombre debe tener al menos 3 caracteres"
        errores.categoria shouldBe "La categoría es obligatoria"
        errores.stockActual shouldBe "Debe ser un entero mayor o igual a cero"
        errores.stockMinimo shouldBe "Debe ser un entero mayor o igual a cero"
        errores.codigoBarras shouldBe "Código de barras inválido (UPC-A o EAN-13)"

        // Válido, pero ya es de la polera.
        vm.escribirProductoValido()
        vm.actualizarCodigoBarras(ean)
        vm.validarFormularioProducto() shouldBe false
        vm.estadoFormularioProducto.value.errores.codigoBarras shouldBe
            "Ese código de barras ya es del producto POL-001"

        // Sin código de barras también sirve: es opcional.
        vm.actualizarCodigoBarras("")
        vm.validarFormularioProducto() shouldBe true
    }

    test("escanear elige el producto; si no existe se avisa en ese campo") {
        val vm = InventarioViewModel(repositorioFalso())

        runTest(dispatcher) {
            vm.seleccionarProductoPorCodigoBarras("036000291452") // válido, pero de ningún producto
            advanceUntilIdle()
            vm.estadoFormularioMovimiento.value.errores.producto shouldBe
                "No hay un producto con el código de barras 036000291452"

            vm.seleccionarProductoPorCodigoBarras(ean)
            advanceUntilIdle()
            vm.estadoFormularioMovimiento.value.codigoProducto shouldBe "POL-001"
            vm.estadoFormularioMovimiento.value.errores.producto.shouldBeNull()
        }

        vm.escaneoFallido()
        vm.errorOperacion.value shouldBe "No se pudo abrir el escáner"
    }

    test("un movimiento incompleto, sin perfil o sobre el máximo se rechaza") {
        val vm = InventarioViewModel(repositorioFalso())

        vm.validarFormularioMovimiento(encargado) shouldBe false
        vm.estadoFormularioMovimiento.value.errores shouldBe FormularioMovimientoErrores(
            producto = "Elige un producto existente", tipo = "Elige un tipo de movimiento",
            cantidad = "La cantidad debe ser un número entero"
        )

        vm.actualizarProductoMovimiento("POL-001")
        vm.actualizarTipoMovimiento(TipoMovimiento.ENTRADA)
        vm.actualizarCantidad("0")
        vm.validarFormularioMovimiento(null) shouldBe false
        vm.estadoFormularioMovimiento.value.errores shouldBe FormularioMovimientoErrores(
            tipo = "Tu perfil no permite este movimiento", cantidad = "La cantidad debe ser mayor que cero"
        )

        // Sumar esto a las 5 unidades desbordaría el Int y el stock quedaría negativo.
        vm.actualizarCantidad(Int.MAX_VALUE.toString())
        vm.validarFormularioMovimiento(encargado) shouldBe false
        vm.estadoFormularioMovimiento.value.errores.cantidad shouldBe "La entrada supera el stock máximo admitido"
    }

    test("si no se pudo guardar el movimiento se avisa y no se pierde lo escrito") {
        val repo = repositorioFalso()
        val vm = InventarioViewModel(repo)
        vm.actualizarProductoMovimiento("POL-001")
        vm.actualizarTipoMovimiento(TipoMovimiento.ENTRADA)
        vm.actualizarCantidad("2")

        fun registrar(usuario: Usuario?) = runTest(dispatcher) {
            vm.registrarMovimiento(usuario)
            advanceUntilIdle()
        }

        registrar(null)
        vm.errorOperacion.value shouldBe "Inicia sesión con un usuario válido"

        // El DAO responde false cuando el stock ya no es el que se leyó.
        coEvery { repo.registrarMovimiento(any(), any(), any(), any(), any(), any(), any()) } returns false
        registrar(encargado)
        vm.errorOperacion.value shouldBe "El stock cambió. Revisa la cantidad e intenta nuevamente."

        coEvery {
            repo.registrarMovimiento(any(), any(), any(), any(), any(), any(), any())
        } throws IllegalStateException("disco lleno")
        registrar(encargado)
        vm.errorOperacion.value shouldBe "No se pudo guardar. Revisa los datos e intenta nuevamente."

        vm.guardando.value shouldBe false // se puede reintentar
        vm.estadoFormularioMovimiento.value.cantidad shouldBe "2"
        vm.evento.value.shouldBeNull()
    }

    test("el catálogo filtra por texto y categoría, pero las alertas abarcan todo el inventario") {
        val vm = InventarioViewModel(repositorioFalso())

        runTest(dispatcher) {
            // estadoCatalogo solo trabaja mientras alguien lo observa, como la pantalla.
            val pantalla = launch { vm.estadoCatalogo.collect {} }
            advanceUntilIdle()
            vm.estadoCatalogo.value.productos shouldBe listOf(polera, buzo)
            vm.estadoCatalogo.value.categorias shouldBe listOf("Buzos", "Poleras")

            vm.actualizarBusqueda(" POLERA ")
            advanceUntilIdle()
            vm.estadoCatalogo.value.productos shouldBe listOf(polera)
            vm.estadoCatalogo.value.productosEnAlerta shouldBe listOf(buzo) // sigue aunque no se vea

            vm.actualizarBusqueda("buz-0") // también busca por código
            advanceUntilIdle()
            vm.estadoCatalogo.value.productos shouldBe listOf(buzo)

            vm.seleccionarCategoria("Poleras") // los dos filtros se combinan
            advanceUntilIdle()
            vm.estadoCatalogo.value.productos shouldBe emptyList<Producto>()

            vm.limpiarFiltros()
            advanceUntilIdle()
            vm.estadoCatalogo.value.productos shouldBe listOf(polera, buzo)
            pantalla.cancel()
        }
    }

    test("el historial del detalle es el del producto pedido") {
        val repo = repositorioFalso()
        val venta = Movimiento(
            id = 1, codigoProducto = "POL-001", tipo = TipoMovimiento.SALIDA_VENTA, cantidad = 1, usuario = 2
        )
        every { repo.historialDe("POL-001") } returns flowOf(listOf(venta))

        InventarioViewModel(repo).historialDe("POL-001").first() shouldBe listOf(venta)
    }
})
