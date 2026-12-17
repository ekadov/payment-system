package ru.currency.service.service;

class UpdateFailure extends RuntimeException {
    UpdateFailure(String reason) {
        super(reason);
    }
}
