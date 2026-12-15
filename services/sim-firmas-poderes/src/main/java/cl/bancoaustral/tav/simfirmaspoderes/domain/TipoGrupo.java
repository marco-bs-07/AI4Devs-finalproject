package cl.bancoaustral.tav.simfirmaspoderes.domain;

/** Modalidad de firma de un grupo de poderes (readme §1.2.1). */
public enum TipoGrupo {
    /** Basta la firma de cualquiera de sus miembros. */
    INDIVIDUAL,
    /** Deben firmar todos sus miembros. */
    CONJUNTO
}
