package cl.bancoaustral.tav.comun.seguridad;

import cl.bancoaustral.tav.comun.errores.ErrorApi;
import org.springframework.core.MethodParameter;
import org.springframework.web.bind.support.WebDataBinderFactory;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.method.support.ModelAndViewContainer;

/**
 * Inyecta {@link ContextoUsuario} en los controladores. Un endpoint que lo declara exige un token de
 * usuario: con un token de servicio responde 403 ACCESO_DENEGADO.
 */
public class ContextoUsuarioResolver implements HandlerMethodArgumentResolver {

    @Override
    public boolean supportsParameter(MethodParameter parameter) {
        return ContextoUsuario.class.equals(parameter.getParameterType());
    }

    @Override
    public ContextoUsuario resolveArgument(MethodParameter parameter, ModelAndViewContainer mav,
                                           NativeWebRequest request, WebDataBinderFactory binder) {
        Object token = request.getAttribute(FiltroJwtInterno.ATRIBUTO, RequestAttributes.SCOPE_REQUEST);
        if (token instanceof TokenInternoVerificado verificado && verificado.contexto().isPresent()) {
            return verificado.contexto().get();
        }
        throw ErrorApi.accesoDenegado("Se requiere el contexto de un usuario");
    }
}
