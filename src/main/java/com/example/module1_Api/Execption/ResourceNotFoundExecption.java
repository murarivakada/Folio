package com.example.module1_Api.Execption;

public class ResourceNotFoundExecption extends RuntimeException {
    public ResourceNotFoundExecption(String message) {
        super(message);
    }
}
