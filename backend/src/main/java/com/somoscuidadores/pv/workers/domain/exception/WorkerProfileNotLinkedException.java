package com.somoscuidadores.pv.workers.domain.exception;

import com.somoscuidadores.pv.shared.domain.exception.NotFoundException;

public class WorkerProfileNotLinkedException extends NotFoundException {

    public WorkerProfileNotLinkedException() {
        super("perfil-no-vinculado", "Tu usuario no está vinculado a una ficha de trabajador. Avisa a la oficina.");
    }
}
