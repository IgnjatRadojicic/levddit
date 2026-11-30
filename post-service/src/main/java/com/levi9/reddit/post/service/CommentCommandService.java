package com.levi9.reddit.post.service;

import com.levi9.reddit.post.client.CommunityDirectory;
import com.levi9.reddit.post.dto.CommentDTO;
import com.levi9.reddit.post.dto.CreateCommentDTO;
import com.levi9.reddit.post.entity.Actor;
import com.levi9.reddit.post.entity.Post;
import com.levi9.reddit.post.exception.CommunityUnavailableException;
import com.levi9.reddit.post.exception.NotCommunityMemberException;
import com.levi9.reddit.post.exception.PostNotFoundException;
import com.levi9.reddit.post.repository.PostRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** Checks remote community state without holding a database transaction. */
@Service
@RequiredArgsConstructor
public class CommentCommandService {
    private final PostRepository posts;
    private final CommunityDirectory communities;
    private final CommentWriter writer;

    public CommentDTO create(long postId, CreateCommentDTO request, Actor actor) {
        Post post = posts.findByIdAndRemovedAtIsNull(postId)
                .orElseThrow(() -> new PostNotFoundException(postId));
        long communityId = post.getCommunityId();
        communities.findActiveName(communityId).orElseThrow(() -> new CommunityUnavailableException(communityId));
        if (!communities.isMember(communityId, actor.id())) {
            throw new NotCommunityMemberException(communityId);
        }
        return writer.create(postId, request, actor);
    }

    public void delete(long commentId, Actor actor) {
        writer.delete(commentId, actor);
    }
}
