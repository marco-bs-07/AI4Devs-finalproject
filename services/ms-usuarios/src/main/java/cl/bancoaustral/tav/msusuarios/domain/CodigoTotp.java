package cl.bancoaustral.tav.msusuarios.domain;

/** Código vigente del token virtual y los segundos que le quedan (1 a 30). */
public record CodigoTotp(String codigo, int segundosRestantes) {}
