package cl.bancoaustral.tav.msusuarios.infrastructure.web;

import java.util.List;
import java.util.UUID;

public record EmpresaResponse(UUID empresaId, String rut, String razonSocial, String tipo,
                              List<String> funcionalidades) {}
