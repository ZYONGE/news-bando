package com.newsbando.home;

import java.io.IOException;

import javax.servlet.ServletException;
import javax.servlet.annotation.WebServlet;
import javax.servlet.http.HttpServlet;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;

/**
 * 첫 화면(홈)을 보여주는 서블릿.
 * 빈 문자열 매핑("")은 사이트 첫 주소(예: /newsbando/)에만 연결된다.
 */
@WebServlet("")
public class HomeServlet extends HttpServlet {

    /**
     * 사이트 첫 주소로 들어온 GET 요청을 받아 홈 화면 JSP로 넘긴다.
     *
     * @param request  브라우저가 보낸 요청
     * @param response 브라우저로 돌려줄 응답
     * @throws ServletException JSP를 처리하다 오류가 난 경우
     * @throws IOException      응답을 쓰다 입출력 오류가 난 경우
     */
    @Override
    protected void doGet(HttpServletRequest request, HttpServletResponse response)
            throws ServletException, IOException {
        request.getRequestDispatcher("/WEB-INF/views/home/home.jsp").forward(request, response);
    }
}
