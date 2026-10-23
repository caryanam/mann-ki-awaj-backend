/*package com.tours.config;



import jakarta.servlet.*;

import jakarta.servlet.http.*;

import lombok.RequiredArgsConstructor;

import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;

import org.springframework.security.core.context.SecurityContextHolder;

import org.springframework.security.core.userdetails.UserDetails;

import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;

import org.springframework.stereotype.Component;

import org.springframework.web.filter.OncePerRequestFilter;



import java.io.IOException;



@Component

@RequiredArgsConstructor

public class JwtFilter extends OncePerRequestFilter {



    private final JwtService jwtService;

    private final CustomUserDetailsService userDetailsService;



    @Override

    protected void doFilterInternal(

            HttpServletRequest request,

            HttpServletResponse response,

            FilterChain filterChain)

            throws ServletException, IOException {



        String path = request.getServletPath();



        if (path.startsWith("/swagger-ui")

                || path.startsWith("/v3/api-docs")

                || path.startsWith("/webjars")

                || path.equals("/swagger-ui.html")

                || path.startsWith("/api/auth")) {



            filterChain.doFilter(request, response);

            return;

        }



        String header = request.getHeader("Authorization");



        if (header == null || !header.startsWith("Bearer ")) {

            filterChain.doFilter(request, response);

            return;

        }



        String token = header.substring(7);



        String username = jwtService.extractUsername(token);



        if (username != null &&

                SecurityContextHolder.getContext().getAuthentication() == null) {



            UserDetails user =

                    userDetailsService.loadUserByUsername(username);
            System.out.println("Username : " + username);
            System.out.println("Authorities : " + user.getAuthorities());


            if (jwtService.validateToken(token, user)) {



                UsernamePasswordAuthenticationToken auth =

                        new UsernamePasswordAuthenticationToken(

                                user,

                                null,

                                user.getAuthorities());



                auth.setDetails(

                        new WebAuthenticationDetailsSource()

                                .buildDetails(request));



                SecurityContextHolder.getContext()

                        .setAuthentication(auth);

            }

        }



        filterChain.doFilter(request, response);

    }

}

 */
package com.mka.config;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

@Component
@RequiredArgsConstructor
public class JwtFilter extends OncePerRequestFilter {

    private final JwtService jwtService;
    private final CustomUserDetailsService userDetailsService;

    private static final java.util.List<String> ALLOWED_ORIGIN_PREFIXES = java.util.List.of(
            "https://awaazmanki.com",
            "https://www.awaazmanki.com",
            "https://api.awaazmanki.com",
            "http://localhost:",
            "http://127.0.0.1:"
    );

    private boolean isAllowedOrigin(String origin) {
        if (origin == null || origin.isBlank()) return false;
        String clean = origin.trim().toLowerCase(java.util.Locale.ROOT);
        if (clean.equals("http://localhost") || clean.equals("http://127.0.0.1")) return true;
        for (String prefix : ALLOWED_ORIGIN_PREFIXES) {
            if (clean.startsWith(prefix.toLowerCase(java.util.Locale.ROOT))) {
                return true;
            }
        }
        return false;
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain)
            throws ServletException, IOException {

        String path = request.getServletPath();

        if ("OPTIONS".equalsIgnoreCase(request.getMethod())
                || path.startsWith("/swagger-ui")
                || path.startsWith("/v3/api-docs")
                || path.startsWith("/webjars")
                || path.equals("/swagger-ui.html")
                || path.startsWith("/api/auth")) {

            filterChain.doFilter(request, response);
            return;
        }

        String header = request.getHeader("Authorization");

        if (header == null || !header.startsWith("Bearer ")) {
            filterChain.doFilter(request, response);
            return;
        }

        try {

            String token = header.substring(7);

            String username = jwtService.extractUsername(token);

            if (username != null
                    && SecurityContextHolder.getContext()
                    .getAuthentication() == null) {

                UserDetails user =
                        userDetailsService.loadUserByUsername(username);

               /* System.out.println("Username: " + username);
                System.out.println(
                        "Authorities: " + user.getAuthorities()
                ); */

                if (jwtService.validateToken(token, user)) {

                    UsernamePasswordAuthenticationToken authentication =
                            new UsernamePasswordAuthenticationToken(
                                    user,
                                    null,
                                    user.getAuthorities()
                            );

                    authentication.setDetails(
                            new WebAuthenticationDetailsSource()
                                    .buildDetails(request)
                    );

                    SecurityContextHolder.getContext()
                            .setAuthentication(authentication);
                }
            }

        } catch (Exception exception) {

            SecurityContextHolder.clearContext();

            response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
            response.setContentType("application/json");
            response.setCharacterEncoding("UTF-8");

            String origin = request.getHeader("Origin");
            if (isAllowedOrigin(origin)) {
                response.setHeader("Access-Control-Allow-Origin", origin);
                response.setHeader("Access-Control-Allow-Credentials", "true");
                response.setHeader("Access-Control-Allow-Headers", "*");
                response.setHeader("Access-Control-Allow-Methods", "GET, POST, PUT, PATCH, DELETE, OPTIONS");
            }

            response.getWriter().write("""
                    {
                      "success": false,
                      "status": 401,
                      "message": "Invalid or expired token. Please login again."
                    }
                    """);

            return;
        }

        filterChain.doFilter(request, response);
    }
}
