package com.somoscuidadores.pv.system.application.port.input;

import com.somoscuidadores.pv.system.domain.model.SystemInfo;

/** Puerto de entrada. */
public interface GetSystemInfoUseCase {

    SystemInfo get();
}
