package co.ranikstore.storeconfig.service;

public class StoreLogoNotFoundException extends RuntimeException {
    public StoreLogoNotFoundException() {
        super("El perfil del negocio no tiene un logo configurado.");
    }
}
