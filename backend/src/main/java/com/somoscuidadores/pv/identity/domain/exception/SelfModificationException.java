package com.somoscuidadores.pv.identity.domain.exception;

import com.somoscuidadores.pv.shared.domain.exception.BusinessRuleException;

public class SelfModificationException extends BusinessRuleException {

    public SelfModificationException() {
        super("auto-modificacion", "No puedes cambiar tu propio rol ni desactivar tu propia cuenta.");
    }
}
