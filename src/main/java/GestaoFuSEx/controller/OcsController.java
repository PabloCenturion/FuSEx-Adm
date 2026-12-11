package GestaoFuSEx.controller;

import GestaoFuSEx.entity.OcsEntity;
import GestaoFuSEx.service.OcsService;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/ocs")
@CrossOrigin(origins = "*")
public class OcsController {

    private final OcsService service;

    public OcsController(OcsService service) {
        this.service = service;
    }

    @GetMapping
    public List<OcsEntity> listarTodos() {
        return service.listarTodos();
    }

    @GetMapping("/{id}")
    public OcsEntity buscarPorId(@PathVariable Long id) {
        return service.buscarPorId(id);
    }

    @PostMapping
    public OcsEntity salvar(@RequestBody OcsEntity ocs) {
        return service.salvar(ocs);
    }

    @PutMapping("/{id}")
    public OcsEntity atualizar(
            @PathVariable Long id,
            @RequestBody OcsEntity ocs) {

        return service.atualizar(id, ocs);
    }

    @DeleteMapping("/{id}")
    public void excluir(@PathVariable Long id) {
        service.deletar(id);
    }
}