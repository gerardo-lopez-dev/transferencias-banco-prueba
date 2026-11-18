/** Generated from app/api/openapi.yaml — do not edit; run npm run gen:api. */

export interface paths {
    "/api/v1/auth/login": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /** Authenticate a user and obtain an access token */
        post: operations["login"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/accounts": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** List the accounts of the authenticated customer */
        get: operations["listAccounts"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/v1/accounts/{id}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** Get one account of the authenticated customer */
        get: operations["getAccount"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
}
export type webhooks = Record<string, never>;
export interface components {
    schemas: {
        LoginRequest: {
            username: string;
            password: string;
        };
        LoginResponse: {
            accessToken: string;
            /** @constant */
            tokenType: "Bearer";
            /** @description Token lifetime in seconds. */
            expiresIn: number;
            username: string;
            /** @enum {string} */
            role: "CLIENTE" | "OPERADOR";
        };
        Account: {
            /** Format: uuid */
            id: string;
            /** @example ****1234 */
            maskedNumber: string;
            /** @enum {string} */
            currency: "PYG" | "USD";
            /** @description Decimal amount as text (never a JSON number). */
            balance: string;
            /** @enum {string} */
            status: "ACTIVE" | "INACTIVE";
        };
        /** @description Problem Details (RFC 9457) with stable business code and correlation id. */
        Problem: {
            type: string;
            title: string;
            status: number;
            detail: string;
            instance?: string;
            /**
             * @description Stable machine-readable code.
             * @example INVALID_REQUEST
             * @example INVALID_CREDENTIALS
             * @example UNAUTHORIZED
             * @example FORBIDDEN
             * @example ACCOUNT_NOT_FOUND
             * @example INTERNAL_ERROR
             */
            code: string;
            correlationId: string;
            /** @description Field errors (validation failures only). */
            errors?: {
                field: string;
                message: string;
            }[];
        };
    };
    responses: {
        /** @description Invalid request */
        BadRequest: {
            headers: {
                "X-Correlation-Id": components["headers"]["CorrelationId"];
                [name: string]: unknown;
            };
            content: {
                "application/problem+json": components["schemas"]["Problem"];
            };
        };
        /** @description Missing, invalid or expired credentials */
        Unauthorized: {
            headers: {
                "X-Correlation-Id": components["headers"]["CorrelationId"];
                [name: string]: unknown;
            };
            content: {
                "application/problem+json": components["schemas"]["Problem"];
            };
        };
        /** @description Not allowed to perform this operation */
        Forbidden: {
            headers: {
                "X-Correlation-Id": components["headers"]["CorrelationId"];
                [name: string]: unknown;
            };
            content: {
                "application/problem+json": components["schemas"]["Problem"];
            };
        };
        /** @description Resource not found (also returned for resources owned by another customer) */
        NotFound: {
            headers: {
                "X-Correlation-Id": components["headers"]["CorrelationId"];
                [name: string]: unknown;
            };
            content: {
                "application/problem+json": components["schemas"]["Problem"];
            };
        };
        /** @description Unexpected error */
        InternalError: {
            headers: {
                "X-Correlation-Id": components["headers"]["CorrelationId"];
                [name: string]: unknown;
            };
            content: {
                "application/problem+json": components["schemas"]["Problem"];
            };
        };
    };
    parameters: {
        /** @description Request correlation id. Ignored and regenerated if it does not match the pattern. */
        CorrelationId: string;
    };
    requestBodies: never;
    headers: {
        /** @description Correlation id of the request (echoed or generated). */
        CorrelationId: string;
    };
    pathItems: never;
}
export type $defs = Record<string, never>;
export interface operations {
    login: {
        parameters: {
            query?: never;
            header?: {
                /** @description Request correlation id. Ignored and regenerated if it does not match the pattern. */
                "X-Correlation-Id"?: components["parameters"]["CorrelationId"];
            };
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["LoginRequest"];
            };
        };
        responses: {
            /** @description Authenticated */
            200: {
                headers: {
                    "X-Correlation-Id": components["headers"]["CorrelationId"];
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["LoginResponse"];
                };
            };
            400: components["responses"]["BadRequest"];
            /** @description Invalid credentials (code `INVALID_CREDENTIALS`, same body for unknown user, wrong password and inactive user) */
            401: {
                headers: {
                    "X-Correlation-Id": components["headers"]["CorrelationId"];
                    [name: string]: unknown;
                };
                content: {
                    /**
                     * @example {
                     *       "type": "urn:bancoprueba:problem:invalid-credentials",
                     *       "title": "Credenciales inválidas",
                     *       "status": 401,
                     *       "detail": "Usuario o contraseña inválidos.",
                     *       "instance": "/api/v1/auth/login",
                     *       "code": "INVALID_CREDENTIALS",
                     *       "correlationId": "6f1c2b7e-0d1a-4c55-9d5b-3b0f4a2f9a10"
                     *     }
                     */
                    "application/problem+json": components["schemas"]["Problem"];
                };
            };
            500: components["responses"]["InternalError"];
        };
    };
    listAccounts: {
        parameters: {
            query?: never;
            header?: {
                /** @description Request correlation id. Ignored and regenerated if it does not match the pattern. */
                "X-Correlation-Id"?: components["parameters"]["CorrelationId"];
            };
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description Accounts of the authenticated customer */
            200: {
                headers: {
                    "X-Correlation-Id": components["headers"]["CorrelationId"];
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Account"][];
                };
            };
            401: components["responses"]["Unauthorized"];
            403: components["responses"]["Forbidden"];
            500: components["responses"]["InternalError"];
        };
    };
    getAccount: {
        parameters: {
            query?: never;
            header?: {
                /** @description Request correlation id. Ignored and regenerated if it does not match the pattern. */
                "X-Correlation-Id"?: components["parameters"]["CorrelationId"];
            };
            path: {
                id: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description The account */
            200: {
                headers: {
                    "X-Correlation-Id": components["headers"]["CorrelationId"];
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Account"];
                };
            };
            400: components["responses"]["BadRequest"];
            401: components["responses"]["Unauthorized"];
            403: components["responses"]["Forbidden"];
            404: components["responses"]["NotFound"];
            500: components["responses"]["InternalError"];
        };
    };
}
