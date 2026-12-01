package com.levi9.reddit.post.dto;

/**
 * A user's karma: the summed scores of their posts and comments that are not removed.
 *
 * @param username     the username as it was asked for
 * @param postKarma    sum of the scores of the user's posts
 * @param commentKarma sum of the scores of the user's comments
 * @param karma        postKarma + commentKarma; 0 for a user with no posts or comments
 */
public record KarmaDTO(String username, long postKarma, long commentKarma, long karma) {
}
