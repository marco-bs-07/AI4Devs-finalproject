/** Reloj inyectable: toda lógica de fechas usa esto, nunca Date.now() directo (CLAUDE.md). */
export type Reloj = () => Date;

export const relojSistema: Reloj = () => new Date();

export const segundos = (reloj: Reloj): number => Math.floor(reloj().getTime() / 1000);
