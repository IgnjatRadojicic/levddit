/**
 * Community-service's view of post-service. Posts live in post-service's database, so shutting a community down has
 * to cross this boundary: {@link com.levi9.reddit.community.client.PostServiceClient} leads to the HTTP client that
 * calls post-service's {@code /internal} endpoints over the private network.
 */
package com.levi9.reddit.community.client;
