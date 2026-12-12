package com.github.tvbox.osc.util;

import com.github.tvbox.osc.bean.Movie;
import com.github.tvbox.osc.bean.MovieSort;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class ContentFilterTest {
    private static Movie.Video video(String name,String type,String url) {
        Movie.Video result = new Movie.Video();
        result.name=name;
        result.type=type;
        if (url!=null) {
            result.urlBean=new Movie.Video.UrlBean();
            Movie.Video.UrlBean.UrlInfo normal=new Movie.Video.UrlBean.UrlInfo();
            normal.flag="高清";
            normal.urls=url;
            result.urlBean.infoList=Collections.singletonList(normal);
        }
        return result;
    }

    @Test public void sanitizesCategorizedMediaWithoutRemovingNormalTitles() {
        Movie.Video normal=video("爱情纪录片","电视 / 纪录片",null);
        Movie.Video educational=video("色情危害专题纪录片","健康教育",null);
        Movie.Video broad=video("十八岁那年","青春剧 18+",null);
        Movie.Video blocked=video("未标记标题","电影 / 成人影视",null);
        assertEquals(Arrays.asList(normal,educational,broad),
                ContentFilter.keepVideos(Arrays.asList(normal,educational,broad,blocked)));
    }

    @Test public void removesOnlyMatchingEpisodesFromMixedLineAndRetainsOrder() {
        Movie.Video normal=video("节目A","电影","第1集$https://media.example/play/one#擦边直播$https://media.example/play/two#第3集$https://media.example/play/three");
        Movie.Video blocked=video("节目B","电影","正片$https://media.example/%70orn/item");
        assertEquals(Collections.singletonList(normal),ContentFilter.keepVideos(Arrays.asList(normal,blocked)));
        assertEquals("第1集$https://media.example/play/one#第3集$https://media.example/play/three",normal.urlBean.infoList.get(0).urls);
    }

    @Test public void handlesUnicodeAndDoesNotLookInsideUrlQueries() {
        assertTrue(ContentFilter.blockTitle("ＮＳＦＷ专区"));
        assertTrue(ContentFilter.blockTitle("色\u200b情线路"));
        assertTrue(ContentFilter.blockUrl("https://example.com/%70orn/file"));
        assertTrue(ContentFilter.blockRoute("成人视频源","https://media.example/normal"));
        assertFalse(ContentFilter.blockUrl("https://media.example/science?q=porn"));
        assertFalse(ContentFilter.blockUrl("https://media.example/rapport/capricorn-study"));
        assertFalse(ContentFilter.blockTitle("成人教育"));
        assertFalse(ContentFilter.blockTitle("CCTV-9 纪录"));
        assertFalse(ContentFilter.blockTitle("午夜新闻"));
    }

    @Test public void handlesTraditionalChineseWithoutBlockingNormalAdultEducation() {
        assertTrue(ContentFilter.blockCategory("電影 / 成人頻道"));
        assertTrue(ContentFilter.blockRoute("擦邊直播","https://media.example/watch/one"));
        assertTrue(ContentFilter.blockUrl("https://media.example/成人視頻/one"));
        assertTrue(ContentFilter.blockTitle("三級片"));
        assertFalse(ContentFilter.blockTitle("成人職業教育"));
        assertFalse(ContentFilter.blockTitle("成人影視調查"));
        assertFalse(ContentFilter.blockTitle("反軟色情教育"));
    }

    @Test public void keepsNormalCategoriesAndDropsOnlyMatchingLabels() {
        MovieSort.SortData news=new MovieSort.SortData("news","新闻");
        MovieSort.SortData unsafe=new MovieSort.SortData("x","情色");
        List<MovieSort.SortData> result=ContentFilter.keepCategories(Arrays.asList(news,unsafe));
        assertEquals(Collections.singletonList(news),result);
    }
}
