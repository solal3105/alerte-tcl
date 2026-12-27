//
//  NetworkConfiguration.swift
//  AlerteTCL
//
//  Configuration réseau partagée
//

import Foundation
import Shared

/// Configuration réseau partagée pour tous les services
enum NetworkConfiguration {
    // MARK: - Proxy URL
    /// URL du proxy Cloudflare Worker qui détient les credentials Grand Lyon, partagée avec
    /// l'extension widget (`ProxyEndpoint`, mis à jour par cloudflare-worker/deploy.sh).
    static let proxyBaseURL = ProxyEndpoint.baseURL

    // MARK: - Combien de temps un serveur peut se taire (en secondes)

    /// Véhicules et alertes.
    /// Note: 12s au lieu de 8s pour absorber le cold start réseau (DNS + TLS handshake)
    static let fastTimeout: TimeInterval = 12

    /// Lignes, parkings et chantiers.
    static let sharedTimeout: TimeInterval = 12

    // MARK: - URLSession

    /// Session partagée unique. Une réponse de plus d'un mégaoctet (les chantiers) a une minute pour arriver sur un réseau lent.
    private static let session: URLSession = {
        let config = URLSessionConfiguration.default
        config.timeoutIntervalForResource = 60

        // Cache: explicitly disabled — nous demandons toujours du temps réel.
        // Allouer un URLCache non utilisé gaspille RAM + disque.
        config.requestCachePolicy = .reloadIgnoringLocalCacheData
        config.urlCache = nil

        // Connexion
        config.httpMaximumConnectionsPerHost = 4

        // Compression automatique (gzip/deflate)
        // Note: iOS gère automatiquement Accept-Encoding et décompression

        // Multiplexing HTTP/2 si disponible
        config.httpShouldUsePipelining = true

        // Headers par défaut pour toutes les requêtes
        config.httpAdditionalHeaders = [
            "Accept": "application/json",
            "Accept-Encoding": "gzip, deflate",
            "User-Agent": "AlerteTCL/1.0"
        ]

        return URLSession(configuration: config)
    }()

    /// La réponse à `request`. Un téléphone sans réseau en retrouve souvent dans les secondes qui suivent, au sortir d'un tunnel ou
    /// d'un ascenseur : la requête repart d'elle-même pendant neuf secondes, avant de dire qu'il n'y en a pas.
    static func data(for request: URLRequest) async throws -> (Data, URLResponse) {
        for attempt in 0...3 {
            if attempt > 0 { try await Task.sleep(for: .seconds(3)) }
            do {
                let answer = try await session.data(for: request)
                PhoneNetwork.shared.answered()
                return answer
            } catch let error as URLError where PhoneNetwork.shared.isMissing(errorCode: Int64(error.errorCode)) {
                PhoneNetwork.shared.lost()
            }
        }
        throw ServiceError.offline
    }

    /// La réponse du relais à `request`, une de ses routes en direct (`liveRoute`). Il en donne toujours une en quelques secondes, quitte à
    /// dire que Grand Lyon se tait : sans réponse, c'est donc le réseau qui manque, même si le téléphone croit encore capter.
    static func askRelay(_ request: URLRequest) async throws -> (Data, URLResponse) {
        do {
            return try await data(for: request)
        } catch let error as URLError where error.code == .timedOut {
            PhoneNetwork.shared.lost()
            throw ServiceError.offline
        }
    }

    /// Attend avant de redemander quelque chose : trois secondes au plus tant que le réseau manque (`PhoneNetwork`, module partagé).
    static func pause(milliseconds: Int64) async {
        try? await Task.sleep(for: .milliseconds(PhoneNetwork.shared.pauseMs(ms: milliseconds)))
    }

    /// Demande quelque chose, puis de nouveau tant que cela n'est pas venu, au rythme de `RetryPace` (module partagé) : `ask` dit si la réponse
    /// est là.
    @MainActor static func untilAnswered(_ ask: @MainActor () async -> Bool) async {
        let pace = RetryPace()
        while !Task.isCancelled, !(await ask()) { try? await Task.sleep(for: .milliseconds(pace.nextMs())) }
    }

    // MARK: - Helper pour créer une URLRequest avec le bon timeout
    
    /// Crée une URLRequest avec le timeout spécifié (IMPORTANT: URLRequest.timeoutInterval override la config session!)
    static func request(url: URL, timeout: TimeInterval) -> URLRequest {
        var request = URLRequest(url: url)
        request.timeoutInterval = timeout
        return request
    }
}

