package com.somoscuidadores.pv.system.application.port.in;

import com.somoscuidadores.pv.system.domain.SystemInfo;

/** Puerto de entrada. */
public interface GetSystemInfoUseCase {

    SystemInfo get();
}
