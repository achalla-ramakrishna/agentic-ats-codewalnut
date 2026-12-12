package com.codewalnut.ats.security;

/** A record of another company was asked for by id; answered as "not found" so its existence isn't revealed. */
public class OtherCompanyException extends RuntimeException {

    public OtherCompanyException() {
        super("Not found");
    }
}
