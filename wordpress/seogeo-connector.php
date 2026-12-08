<?php
/**
 * Plugin Name: SeoGeo Connector
 * Description: Lets the SeoGeo platform set the SEO title, meta description and JSON-LD of pages it publishes.
 * Version: 0.1.0
 *
 * Install: copy this file to wp-content/mu-plugins/ (or wp-content/plugins/ and activate it).
 * Without it, pages are still published, but WordPress ignores the SEO fields below.
 * If Yoast SEO or Rank Math is active, it takes over the title and description and this plugin
 * only adds the JSON-LD.
 */

if (!defined('ABSPATH')) {
    exit;
}

add_action('init', function () {
    foreach (['seogeo_seo_title', 'seogeo_meta_description', 'seogeo_json_ld'] as $key) {
        register_post_meta('page', $key, [
            'type' => 'string',
            'single' => true,
            'show_in_rest' => true,
            'auth_callback' => function () {
                return current_user_can('edit_pages');
            },
        ]);
    }
});

function seogeo_seo_plugin_active() {
    return defined('WPSEO_VERSION') || class_exists('RankMath');
}

add_filter('pre_get_document_title', function ($title) {
    if (is_singular('page') && !seogeo_seo_plugin_active()) {
        $custom = get_post_meta(get_queried_object_id(), 'seogeo_seo_title', true);
        if ($custom) {
            return $custom;
        }
    }
    return $title;
});

add_action('wp_head', function () {
    if (!is_singular('page')) {
        return;
    }
    $id = get_queried_object_id();
    if (!seogeo_seo_plugin_active()) {
        $desc = get_post_meta($id, 'seogeo_meta_description', true);
        if ($desc) {
            echo '<meta name="description" content="' . esc_attr($desc) . '">' . "\n";
        }
    }
    $json = get_post_meta($id, 'seogeo_json_ld', true);
    if ($json && json_decode($json) !== null) {
        // Re-encode so the output is always valid JSON and cannot close the script tag.
        echo '<script type="application/ld+json">'
            . wp_json_encode(json_decode($json), JSON_UNESCAPED_SLASHES | JSON_UNESCAPED_UNICODE | JSON_HEX_TAG)
            . "</script>\n";
    }
}, 1);
