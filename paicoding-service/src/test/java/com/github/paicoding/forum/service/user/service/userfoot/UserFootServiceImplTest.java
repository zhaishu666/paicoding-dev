package com.github.paicoding.forum.service.user.service.userfoot;

import com.github.paicoding.forum.api.model.enums.DocumentTypeEnum;
import com.github.paicoding.forum.api.model.enums.OperateTypeEnum;
import com.github.paicoding.forum.service.user.repository.dao.UserFootDao;
import com.github.paicoding.forum.service.user.repository.entity.UserFootDO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DuplicateKeyException;

import static org.junit.jupiter.api.Assertions.*;

import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
public class UserFootServiceImplTest {

    @Mock
    private UserFootDao userFootDao;

    private UserFootServiceImpl service;

    @BeforeEach
    void setUp(){
        service = new UserFootServiceImpl(userFootDao);
    }

    /** 首次点赞：没有行 -> save 一条 praiseStat=1 的记录 */
    @Test
    void firstPraise_shouldInsert() {
        when(userFootDao.getByDocumentAndUserId(14L, 1, 1L)).thenReturn(null);

        UserFootDO result = service.saveOrUpdateUserFoot(
                DocumentTypeEnum.ARTICLE, 14L, 2L, 1L, OperateTypeEnum.PRAISE);

        verify(userFootDao).save(org.mockito.ArgumentMatchers.argThat(f ->
                Long.valueOf(1L).equals(f.getUserId())
                        && Long.valueOf(14L).equals(f.getDocumentId())
                        && Integer.valueOf(1).equals(f.getDocumentType())
                        && Long.valueOf(2L).equals(f.getDocumentUserId())
                        && Integer.valueOf(1).equals(f.getPraiseStat())));
        assertEquals(1, result.getPraiseStat().intValue());
        verify(userFootDao, never()).updateById(any());
    }

    /** 重复点赞：状态已经是 1，compareAndUpdate 不更新 */
    @Test
    void repeatPraise_sameState_noUpdate() {
        UserFootDO row = foot(99L, 1L, 14L, 2L);
        row.setPraiseStat(1);
        when(userFootDao.getByDocumentAndUserId(14L, 1, 1L)).thenReturn(row);

        UserFootDO result = service.saveOrUpdateUserFoot(
                DocumentTypeEnum.ARTICLE, 14L, 2L, 1L, OperateTypeEnum.PRAISE);

        assertSame(row, result);
        verify(userFootDao, never()).updateById(any());
    }

    /** 取消赞：1 -> 2，走 update */
    @Test
    void cancelPraise_shouldUpdateStat() {
        UserFootDO row = foot(99L, 1L, 14L, 2L);
        row.setPraiseStat(1);
        when(userFootDao.getByDocumentAndUserId(14L, 1, 1L)).thenReturn(row);

        UserFootDO result = service.saveOrUpdateUserFoot(
                DocumentTypeEnum.ARTICLE, 14L, 2L, 1L, OperateTypeEnum.CANCEL_PRAISE);

        assertEquals(2, result.getPraiseStat().intValue());
        verify(userFootDao).updateById(row);
    }

    /** 并发首次：save 撞唯一键 -> 重查拿到对方插的行，改走更新分支（防 catch 忘赋值 foot 的回归） */
    @Test
    void concurrentFirstPraise_duplicateKey_reloadAndUpdate() {
        UserFootDO existing = foot(99L, 1L, 14L, 2L);
        existing.setPraiseStat(0); // 对方刚插的未赞状态
        when(userFootDao.getByDocumentAndUserId(14L, 1, 1L)).thenReturn(null, existing);
        when(userFootDao.save(any(UserFootDO.class)))
                .thenThrow(new DuplicateKeyException("duplicate key"));

        UserFootDO result = service.saveOrUpdateUserFoot(
                DocumentTypeEnum.ARTICLE, 14L, 2L, 1L, OperateTypeEnum.PRAISE);

        assertSame(existing, result);                       // 返回的是库里那一行，不是临时 new 的对象
        assertEquals(99L, result.getId());
        assertEquals(1, existing.getPraiseStat().intValue());
        verify(userFootDao, times(2)).getByDocumentAndUserId(14L, 1, 1L);
        verify(userFootDao, times(1)).updateById(existing);
    }

    /** 并发首次：save 撞键后重查仍为空 -> 原异常重抛，不静默成功 */
    @Test
    void concurrentFirstPraise_reloadStillNull_rethrow() {
        when(userFootDao.save(any(UserFootDO.class)))
                .thenThrow(new DuplicateKeyException("duplicate key"));

        assertThrows(DuplicateKeyException.class, () ->
                service.saveOrUpdateUserFoot(DocumentTypeEnum.ARTICLE, 14L, 2L, 1L, OperateTypeEnum.PRAISE));

        verify(userFootDao, never()).updateById(any());
    }

    private static UserFootDO foot(long id, long userId, long documentId, long authorId) {
        UserFootDO foot = new UserFootDO();
        foot.setId(id);
        foot.setUserId(userId);
        foot.setDocumentId(documentId);
        foot.setDocumentType(DocumentTypeEnum.ARTICLE.getCode());
        foot.setDocumentUserId(authorId);
        return foot;
    }
}
