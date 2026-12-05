package com.url.shortly.subscriptions.service;

/**
 * Counts the links that consume an owner's plan quota. Implemented by the
 * links feature so quota policy does not depend on link persistence details.
 */
public interface OwnedLinkCountPort {

    long countActive(Long ownerId);
}
