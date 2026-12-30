package com.khalouda.hotelhub.security;

/** Principal of a request authenticated by the service token. */
public record ServicePrincipal(Long onBehalfOf) {
}
